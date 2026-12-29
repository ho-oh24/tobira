package io.github.hooh24.tobira.browser

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.widget.Toast
import io.github.hooh24.tobira.R

object DownloadHelper {

    /** [listed] is false for a private tab (#88): the download then stays out of the list (#96). */
    fun downloadUrl(
        context: Context,
        url: String,
        userAgent: String? = null,
        contentDisposition: String? = null,
        mimeType: String? = null,
        refererUrl: String? = null,
        explicitCookie: String? = null,
        listed: Boolean = true,
    ) {
        if (url.startsWith("data:", ignoreCase = true)) {
            saveDataUri(context, url, listed)
            return
        }
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        if (uri == null || (scheme != "http" && scheme != "https")) {
            Toast.makeText(context, R.string.toast_download_unsupported, Toast.LENGTH_SHORT).show()
            return
        }

        val resolvedMime = resolveMime(url, mimeType)
        val fileName = fileNameFor(url, contentDisposition, mimeType)

        val request = DownloadManager.Request(uri).apply {
            setTitle(fileName)
            setDescription(uri.host ?: url)
            if (!resolvedMime.isNullOrBlank()) {
                setMimeType(resolvedMime)
            }
            val cookie = explicitCookie ?: CookieManager.getInstance().getCookie(url)
            if (!cookie.isNullOrBlank()) {
                addRequestHeader("Cookie", cookie)
            }
            if (!userAgent.isNullOrBlank()) {
                addRequestHeader("User-Agent", userAgent)
            }
            if (!refererUrl.isNullOrBlank()) {
                addRequestHeader("Referer", refererUrl)
            }
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }

        runCatching {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val tracker = DownloadTracker.get(context)
            if (!listed) tracker.importExisting()
            val id = manager.enqueue(request)
            if (listed) tracker.addManaged(id, fileName, resolvedMime)
            Toast.makeText(
                context,
                context.getString(R.string.toast_download_started, fileName),
                Toast.LENGTH_SHORT,
            ).show()
        }.onFailure {
            if (listed) DownloadTracker.get(context).run {
                failLocal(startLocal(DownloadTarget(fileName, resolvedMime ?: DownloadFiles.GENERIC_MIME_TYPE)))
            }
            Toast.makeText(context, R.string.toast_download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun showSaved(context: Context, fileName: String) {
        Toast.makeText(
            context,
            context.getString(R.string.toast_download_saved, fileName),
            Toast.LENGTH_SHORT,
        ).show()
    }

    fun showFailed(context: Context) {
        Toast.makeText(context, R.string.toast_download_failed, Toast.LENGTH_SHORT).show()
    }

    private fun saveDataUri(context: Context, dataUri: String, listed: Boolean) {
        val tracker = DownloadTracker.get(context)
        val unnamed = DownloadFiles.resolveTarget(null, emptyList(), System.currentTimeMillis(), AndroidMimeLookup)
        val recordKey = if (listed) tracker.startLocal(unnamed) else null
        runCatching {
            val data = DownloadFiles.parseDataUrl(dataUri)
            val target = DownloadFiles.resolveTarget(
                suggestedName = null,
                mimeTypes = listOf(data.mimeType),
                nowMillis = System.currentTimeMillis(),
                lookup = AndroidMimeLookup,
            )
            recordKey?.let { tracker.describeLocal(it, target, data.bytes.size.toLong()) }
            val file = PendingDownload.create(context, target)
            runCatching {
                file.write(data.bytes)
                file.publish()
            }.onFailure { file.discard() }.getOrThrow()
            recordKey?.let { tracker.finishLocal(it, file.uri) }
            target.fileName
        }.onSuccess { fileName ->
            showSaved(context, fileName)
        }.onFailure {
            recordKey?.let(tracker::failLocal)
            showFailed(context)
        }
    }

    /** The name [downloadUrl] saves a file from the web under. */
    fun fileNameFor(url: String, contentDisposition: String?, mimeType: String?): String =
        DownloadFiles.sanitizeFileName(URLUtil.guessFileName(url, contentDisposition, resolveMime(url, mimeType)))

    private fun resolveMime(url: String, mimeType: String?): String? =
        mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: guessMimeFromUrl(url)

    private fun guessMimeFromUrl(url: String): String? {
        val ext = MimeTypeMap.getFileExtensionFromUrl(url)?.lowercase()
        return if (!ext.isNullOrBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        } else {
            null
        }
    }
}

object AndroidMimeLookup : MimeLookup {
    override fun extensionFor(mimeType: String): String? =
        MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)

    override fun mimeTypeFor(extension: String): String? =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
}
