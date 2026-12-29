package io.github.hooh24.tobira.browser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.system.Os
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Opens an HTML file another app hands over (file manager, download notification …) (#50).
 *
 * The sender's content:// grant ends with the activity and the URI cannot be reloaded after a
 * restart, so the file is copied into tobira's cache and served by its own FileProvider. The tab
 * then keeps a URL the WebView can load again on reload or tab restore.
 */
object LocalHtmlImporter {

    private const val DIR = "opened_html"
    private const val MAX_BYTES = 20L * 1024 * 1024
    private val MAX_AGE_MS = TimeUnit.DAYS.toMillis(30)
    private val HTML_EXTENSIONS = setOf("html", "htm", "xhtml")

    /**
     * Whether [uri] is an external `content://` URI safe to read on behalf of another app.
     * `file://` URIs and tobira's own providers are refused so an untrusted caller cannot coerce
     * tobira into copying or uploading its own private app data.
     */
    fun isAllowedExternalContentUri(scheme: String?, authority: String?, ownPackage: String): Boolean {
        if (!scheme.equals("content", ignoreCase = true)) return false
        val auth = authority?.trim().orEmpty()
        if (auth.isEmpty()) return false
        if (auth.equals(ownPackage, ignoreCase = true)) return false
        if (auth.startsWith("$ownPackage.", ignoreCase = true)) return false
        return true
    }

    /** Whether a path resolved from an opened file descriptor lies inside [appDataDir]. */
    fun isAppPrivatePath(resolvedPath: String, appDataDir: String): Boolean {
        val normData = appDataDir.trimEnd('/')
        if (normData.isEmpty()) return false
        val normPath = resolvedPath.trimEnd('/')
        return normPath == normData || normPath.startsWith("$normData/")
    }

    /** Whether [uri] is a local content URI this importer handles (not a web link). */
    fun isLocalFile(uri: Uri): Boolean = uri.scheme.equals("content", ignoreCase = true)

    /** Whether [uri] returned from an external file picker is safe to pass back to a web page. */
    fun isSafePickedUri(context: Context, uri: Uri): Boolean {
        val appCtx = context.applicationContext
        if (!isAllowedExternalContentUri(uri.scheme, uri.authority, appCtx.packageName)) return false
        val dataDir = runCatching { appCtx.dataDir.canonicalPath }.getOrElse { appCtx.applicationInfo.dataDir }
        return runCatching {
            appCtx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val realPath = runCatching { Os.readlink("/proc/self/fd/${pfd.fd}") }.getOrNull()
                realPath == null || !isAppPrivatePath(realPath, dataDir)
            } ?: false
        }.getOrDefault(false)
    }

    /** Start of every URL [import] returns, so history can keep these pages (#56). */
    fun urlPrefix(context: Context): String =
        "content://${context.applicationContext.packageName}.fileprovider/$DIR/"

    /** Copies [uri] and returns the URL to load it from, or null when it cannot or must not be read. */
    fun import(context: Context, uri: Uri): String? {
        val appCtx = context.applicationContext
        if (!isAllowedExternalContentUri(uri.scheme, uri.authority, appCtx.packageName)) return null
        val dataDir = runCatching { appCtx.dataDir.canonicalPath }.getOrElse { appCtx.applicationInfo.dataDir }
        val root = File(appCtx.cacheDir, DIR)
        pruneOld(root)
        val target = File(File(root, UUID.randomUUID().toString()), fileNameFor(appCtx, uri))
        return runCatching {
            target.parentFile?.mkdirs()
            val pfd = appCtx.contentResolver.openFileDescriptor(uri, "r") ?: error("no descriptor")
            pfd.use { descriptor ->
                val realPath = runCatching { Os.readlink("/proc/self/fd/${descriptor.fd}") }.getOrNull()
                if (realPath != null && isAppPrivatePath(realPath, dataDir)) {
                    error("refusing app-private path")
                }
                FileInputStream(descriptor.fileDescriptor).use { source ->
                    target.outputStream().use { sink ->
                        val buffer = ByteArray(DEFAULT_BUFFER)
                        var total = 0L
                        while (true) {
                            val read = source.read(buffer)
                            if (read < 0) break
                            total += read
                            check(total <= MAX_BYTES) { "file too large" }
                            sink.write(buffer, 0, read)
                        }
                    }
                }
            }
            FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", target).toString()
        }.onFailure {
            target.parentFile?.deleteRecursively()
        }.getOrNull()
    }

    /** The sender's file name (so the address bar and title read naturally), ending in .html. */
    private fun fileNameFor(context: Context, uri: Uri): String {
        val displayName = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment
        val safe = displayName.orEmpty()
            .substringAfterLast('/')
            .replace(Regex("[\\\\:*?\"<>|\\x00-\\x1f]"), "_")
            .trim()
            .take(MAX_NAME_LENGTH)
            .ifBlank { "page" }
        // FileProvider picks the MIME type from the extension; keep it text/html.
        val extension = safe.substringAfterLast('.', "").lowercase()
        return if (extension in HTML_EXTENSIONS) safe else "$safe.html"
    }

    private fun pruneOld(root: File) {
        val cutoff = System.currentTimeMillis() - MAX_AGE_MS
        root.listFiles()?.forEach { dir ->
            if (dir.lastModified() < cutoff) dir.deleteRecursively()
        }
    }

    private const val DEFAULT_BUFFER = 64 * 1024
    private const val MAX_NAME_LENGTH = 120
}
