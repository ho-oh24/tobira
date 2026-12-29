package io.github.hooh24.tobira.storage

import io.github.hooh24.tobira.model.DownloadRecord
import io.github.hooh24.tobira.model.DownloadState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What the system DownloadManager says about one download. */
data class ManagerDownload(
    val id: Long,
    /** Null until the file has a name on disk; then it may differ from the one asked for. */
    val fileName: String?,
    val title: String?,
    val mimeType: String?,
    val modifiedAt: Long,
    val totalBytes: Long,
    val receivedBytes: Long,
    val state: DownloadState,
)

/**
 * The download list (#96), newest first. The system's own list is not enough: it drops a download
 * once its file is deleted, and cannot forget one without deleting the file. Thread-safe, because
 * blob downloads report from WebView's bridge thread.
 */
class DownloadStore(private val file: File) {

    private var records: List<DownloadRecord> = emptyList()
    private var imported = false

    init {
        runCatching { if (file.exists()) decode(file.readText(Charsets.UTF_8)) else null }.getOrNull()?.let {
            imported = it.imported
            // Nobody is writing these any more: the app was closed half way.
            records = it.records.map { record ->
                if (record.managerId == null && record.state.isActive) {
                    record.copy(state = DownloadState.FAILED)
                } else {
                    record
                }
            }
        }
    }

    /** Whether [sync] has added the downloads made before this list existed. */
    val isImported: Boolean
        @Synchronized get() = imported

    @Synchronized
    fun getAll(): List<DownloadRecord> = records

    /** Adds [record], replacing one with the same key. */
    fun put(record: DownloadRecord) = edit { current -> listOf(record) + current.filter { it.key != record.key } }

    fun update(key: String, change: (DownloadRecord) -> DownloadRecord) =
        edit { current -> current.map { if (it.key == key) change(it) else it } }

    fun remove(key: String) = edit { current -> current.filter { it.key != key } }

    /**
     * Takes over what the DownloadManager reports. [knownKeys] are the keys that existed before it
     * was asked, so that a download started meanwhile does not look lost. The first call also adds
     * downloads made before this list existed.
     */
    @Synchronized
    fun sync(downloads: List<ManagerDownload>, knownKeys: Set<String>) {
        val firstTime = !imported
        imported = true
        edit(force = firstTime) { merge(it, downloads, knownKeys, addUnknown = firstTime) }
    }

    @Synchronized
    private fun edit(force: Boolean = false, change: (List<DownloadRecord>) -> List<DownloadRecord>) {
        val before = records
        records = change(before).sortedByDescending { it.createdAt }.take(MAX_ENTRIES)
        // Progress alone is not worth a write every second.
        if (force || records.map(::withoutProgress) != before.map(::withoutProgress)) {
            // A full disk must not break the download itself.
            runCatching { writeAtomically(file, encode(records, imported)) }
        }
    }

    private fun withoutProgress(record: DownloadRecord): DownloadRecord =
        if (record.state.isActive) record.copy(receivedBytes = 0) else record

    class Saved(val records: List<DownloadRecord>, val imported: Boolean)

    companion object {
        const val MAX_ENTRIES = 500

        internal fun merge(
            records: List<DownloadRecord>,
            downloads: List<ManagerDownload>,
            knownKeys: Set<String>,
            addUnknown: Boolean,
        ): List<DownloadRecord> {
            val byId = downloads.associateBy { it.id }
            val merged = records.map { record ->
                val id = record.managerId
                if (id == null || record.key !in knownKeys) return@map record
                val download = byId[id]
                when {
                    download != null -> record.updatedFrom(download)
                    record.state == DownloadState.FAILED -> record
                    else -> record.copy(state = DownloadState.MISSING)
                }
            }
            if (!addUnknown) return merged
            val present = records.mapNotNull { it.managerId }.toSet()
            return merged + downloads.filter { it.id !in present }.map { download ->
                DownloadRecord(
                    key = DownloadRecord.managerKey(download.id),
                    managerId = download.id,
                    uri = null,
                    fileName = "",
                    mimeType = "",
                    createdAt = download.modifiedAt,
                    totalBytes = -1,
                    receivedBytes = 0,
                    state = download.state,
                ).updatedFrom(download)
            }
        }

        private fun DownloadRecord.updatedFrom(download: ManagerDownload) = copy(
            fileName = download.fileName?.ifBlank { null } ?: fileName.ifBlank { download.title.orEmpty() },
            mimeType = download.mimeType?.ifBlank { null } ?: mimeType,
            totalBytes = download.totalBytes,
            receivedBytes = download.receivedBytes,
            // The system still calls it done when the file is gone; only looking for it can tell.
            state = if (state == DownloadState.MISSING && download.state == DownloadState.DONE) state else download.state,
        )

        fun encode(records: List<DownloadRecord>, imported: Boolean): String {
            val array = JSONArray()
            for (record in records) {
                array.put(
                    JSONObject().apply {
                        put("key", record.key)
                        record.managerId?.let { put("managerId", it) }
                        record.uri?.let { put("uri", it) }
                        put("fileName", record.fileName)
                        put("mimeType", record.mimeType)
                        put("createdAt", record.createdAt)
                        put("totalBytes", record.totalBytes)
                        put("receivedBytes", record.receivedBytes)
                        put("state", record.state.id)
                    },
                )
            }
            return JSONObject().apply {
                put("version", 1)
                put("imported", imported)
                put("entries", array)
            }.toString()
        }

        fun decode(json: String): Saved {
            val root = JSONObject(json)
            val array = root.optJSONArray("entries") ?: JSONArray()
            val records = buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        DownloadRecord(
                            key = obj.optString("key").ifBlank { continue },
                            managerId = if (obj.has("managerId")) obj.optLong("managerId") else null,
                            uri = obj.optString("uri").ifBlank { null },
                            fileName = obj.optString("fileName"),
                            mimeType = obj.optString("mimeType"),
                            createdAt = obj.optLong("createdAt"),
                            totalBytes = obj.optLong("totalBytes", -1),
                            receivedBytes = obj.optLong("receivedBytes"),
                            state = DownloadState.fromId(obj.optString("state")) ?: continue,
                        ),
                    )
                }
            }
            return Saved(records, root.optBoolean("imported"))
        }
    }
}
