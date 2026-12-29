package io.github.hooh24.tobira.browser

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import io.github.hooh24.tobira.model.DownloadRecord
import io.github.hooh24.tobira.model.DownloadState
import io.github.hooh24.tobira.storage.DownloadStore
import io.github.hooh24.tobira.storage.ManagerDownload
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Knows every download tobira made (#96): those handed to the system DownloadManager, and files
 * tobira writes itself ("local": blob: and data: URLs), which report their progress here.
 */
class DownloadTracker private constructor(private val context: Context) {

    // Not backed up: the ids and URIs mean nothing, or another file, on a different device.
    private val store = DownloadStore(File(context.noBackupFilesDir, "downloads.json"))
    private val manager = context.getSystemService(DownloadManager::class.java)

    /** How to stop each running local download; false when it is over already. */
    private val cancelers = ConcurrentHashMap<String, () -> Boolean>()

    /** Finished downloads whose file was looked for since the last full check. */
    private val checkedKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "download-list").apply { isDaemon = true }
    }

    fun records(): List<DownloadRecord> = store.getAll()

    /**
     * Takes over the downloads made before the list existed now, so that a private one (#88) about
     * to start is not mistaken for one of them later.
     */
    fun importExisting() {
        if (store.isImported) return
        val knownKeys = store.getAll().map { it.key }.toSet()
        queryManager()?.let { store.sync(it, knownKeys) }
    }

    fun addManaged(id: Long, fileName: String, mimeType: String?) {
        store.put(
            newRecord(
                key = DownloadRecord.managerKey(id),
                managerId = id,
                target = DownloadTarget(fileName, mimeType ?: DownloadFiles.GENERIC_MIME_TYPE),
                state = DownloadState.WAITING,
            ),
        )
    }

    /** Returns the key for the other local calls. [cancel] gets it too; it returns false if too late. */
    fun startLocal(target: DownloadTarget, cancel: ((key: String) -> Boolean)? = null): String {
        val key = "local:${UUID.randomUUID()}"
        if (cancel != null) cancelers[key] = { cancel(key) }
        store.put(newRecord(key, managerId = null, target = target, state = DownloadState.RUNNING))
        return key
    }

    fun describeLocal(key: String, target: DownloadTarget, totalBytes: Long) {
        store.update(key) {
            it.copy(fileName = target.fileName, mimeType = target.mimeType, totalBytes = totalBytes)
        }
    }

    fun progressLocal(key: String, receivedBytes: Long) {
        store.update(key) { it.copy(receivedBytes = receivedBytes) }
    }

    fun finishLocal(key: String, uri: Uri) {
        cancelers.remove(key)
        store.update(key) { it.copy(uri = uri.toString(), state = DownloadState.DONE) }
    }

    fun failLocal(key: String) {
        cancelers.remove(key)
        store.update(key) { it.copy(state = DownloadState.FAILED) }
    }

    /**
     * Brings the list up to date off the main thread, then calls [onDone] on it. Finished files are
     * looked for once, or again when [recheckFiles].
     */
    fun refresh(recheckFiles: Boolean, onDone: (List<DownloadRecord>) -> Unit) = inBackground(onDone) {
        val knownKeys = store.getAll().map { it.key }.toSet()
        // Without an answer nothing is known; the downloads are not gone.
        queryManager()?.let { store.sync(it, knownKeys) }
        if (recheckFiles) checkedKeys.clear()
        for (record in store.getAll()) {
            val finished = record.state == DownloadState.DONE || record.state == DownloadState.MISSING
            if (!finished || !checkedKeys.add(record.key)) continue
            val checked = checkFile(record)
            if (checked != record) store.update(record.key) { checked }
        }
        store.getAll()
    }

    /** Stops a running download and drops it from the list; does nothing if it has just finished. */
    fun cancel(record: DownloadRecord, onDone: () -> Unit) = inBackground({ _: Unit -> onDone() }) {
        val id = record.managerId
        val canceled = if (id != null) {
            // remove() would delete a finished file as well.
            val current = queryManager()?.firstOrNull { it.id == id }
            current?.state?.isActive == true && manager.remove(id) > 0
        } else {
            cancelers[record.key]?.invoke() == true
        }
        if (canceled) {
            cancelers.remove(record.key)
            store.remove(record.key)
        }
    }

    /** Drops a download from the list; the file stays. */
    fun forget(record: DownloadRecord) = store.remove(record.key)

    /** Deletes the file and drops the download from the list. Reports false if that failed. */
    fun deleteFile(record: DownloadRecord, onDone: (Boolean) -> Unit) = inBackground(onDone) {
        runCatching {
            val id = record.managerId
            if (id != null) {
                manager.remove(id)
            } else {
                record.uri?.let { context.contentResolver.delete(Uri.parse(it), null, null) }
            }
        }.onSuccess { store.remove(record.key) }.isSuccess
    }

    /** A URI other apps can be allowed to read, or null if there is no file. */
    fun uriFor(record: DownloadRecord): Uri? =
        if (record.managerId != null) {
            manager.getUriForDownloadedFile(record.managerId)
        } else {
            record.uri?.let(Uri::parse)
        }

    private fun <T> inBackground(onDone: (T) -> Unit, task: () -> T) {
        worker.execute {
            val result = task()
            context.mainExecutor.execute { onDone(result) }
        }
    }

    private fun newRecord(key: String, managerId: Long?, target: DownloadTarget, state: DownloadState) =
        DownloadRecord(
            key = key,
            managerId = managerId,
            uri = null,
            fileName = target.fileName,
            mimeType = target.mimeType,
            createdAt = System.currentTimeMillis(),
            totalBytes = -1,
            receivedBytes = 0,
            state = state,
        )

    /** [record] with its real name and size, or marked missing. */
    private fun checkFile(record: DownloadRecord): DownloadRecord = try {
        val uri = uriFor(record) ?: throw FileNotFoundException()
        val name = if (record.managerId == null) displayName(uri) else record.fileName
        val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1
        record.copy(
            fileName = name,
            totalBytes = if (size >= 0) size else record.totalBytes,
            state = DownloadState.DONE,
        )
    } catch (_: FileNotFoundException) {
        record.copy(state = DownloadState.MISSING)
    } catch (_: Exception) {
        // Could not look; keep what was known.
        record
    }

    /** The name MediaStore gave the file; it renames duplicates. Files in the trash do not count. */
    private fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: throw FileNotFoundException()

    private fun queryManager(): List<ManagerDownload>? = runCatching {
        manager.query(DownloadManager.Query())?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            val localUriCol = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)
            val titleCol = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)
            val mimeTypeCol = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE)
            val modifiedAtCol = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)
            val totalBytesCol = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val receivedBytesCol = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val statusCol = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ManagerDownload(
                            id = cursor.getLong(idCol),
                            fileName = cursor.getString(localUriCol)?.let { Uri.parse(it).lastPathSegment },
                            title = cursor.getString(titleCol),
                            mimeType = cursor.getString(mimeTypeCol),
                            modifiedAt = cursor.getLong(modifiedAtCol),
                            totalBytes = cursor.getLong(totalBytesCol),
                            receivedBytes = cursor.getLong(receivedBytesCol),
                            state = when (cursor.getLong(statusCol).toInt()) {
                                DownloadManager.STATUS_SUCCESSFUL -> DownloadState.DONE
                                DownloadManager.STATUS_FAILED -> DownloadState.FAILED
                                DownloadManager.STATUS_RUNNING -> DownloadState.RUNNING
                                else -> DownloadState.WAITING
                            },
                        ),
                    )
                }
            }
        }
    }.getOrNull()

    companion object {
        @Volatile
        private var instance: DownloadTracker? = null

        fun get(context: Context): DownloadTracker = instance ?: synchronized(this) {
            instance ?: DownloadTracker(context.applicationContext).also { instance = it }
        }
    }
}
