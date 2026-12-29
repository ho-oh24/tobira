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
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.Executors

object DownloadHelper {

    private const val MAX_REDIRECTS = 20
    private const val TIMEOUT_MS = 30_000
    private const val BUFFER_BYTES = 64 * 1024
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    private val downloadExecutor = Executors.newCachedThreadPool { task ->
        Thread(task, "tobira-download").apply { isDaemon = true }
    }

    /**
     * Applies `strict-origin-when-cross-origin` to [refererUrl] when requesting [targetUrl],
     * stripping fragments and userinfo so credentials and full cross-site paths never leak.
     */
    internal fun sanitizeReferer(refererUrl: String?, targetUrl: String): String? {
        if (refererUrl.isNullOrBlank()) return null
        val ref = runCatching { URI(refererUrl.trim().substringBefore('#')) }.getOrNull() ?: return null
        val target = runCatching { URI(targetUrl.trim()) }.getOrNull() ?: return null
        val refScheme = ref.scheme?.lowercase() ?: return null
        val targetScheme = target.scheme?.lowercase() ?: return null
        if ((refScheme != "http" && refScheme != "https") || (targetScheme != "http" && targetScheme != "https")) {
            return null
        }
        if (refScheme == "https" && targetScheme == "http") return null
        val refHost = ref.host?.lowercase() ?: return null
        val targetHost = target.host?.lowercase() ?: return null
        val refPort = effectivePort(refScheme, ref.port)
        val targetPort = effectivePort(targetScheme, target.port)
        val authority = if (ref.port > 0 && ref.port != defaultPort(refScheme)) "$refHost:${ref.port}" else refHost
        return if (refScheme == targetScheme && refHost == targetHost && refPort == targetPort) {
            val path = ref.rawPath?.ifEmpty { "/" } ?: "/"
            val query = ref.rawQuery?.let { "?$it" }.orEmpty()
            "$refScheme://$authority$path$query"
        } else {
            "$refScheme://$authority/"
        }
    }

    private fun defaultPort(scheme: String): Int = if (scheme == "https") 443 else 80

    private fun effectivePort(scheme: String, port: Int): Int = if (port > 0) port else defaultPort(scheme)

    /**
     * Selects the Cookie header for [currentUrl] during a redirect chain starting at [initialUrl]:
     * [explicitCookie] is only used while staying on [initialUrl]'s host; any cross-host hop gets
     * only the cookies belonging to [currentUrl] from [cookieLookup].
     */
    internal fun cookieForHop(
        initialUrl: String,
        currentUrl: String,
        explicitCookie: String?,
        cookieLookup: (String) -> String?,
    ): String? {
        if (!explicitCookie.isNullOrBlank()) {
            val initialHost = runCatching { URI(initialUrl).host?.lowercase() }.getOrNull()
            val currentHost = runCatching { URI(currentUrl).host?.lowercase() }.getOrNull()
            if (initialHost != null && initialHost == currentHost) return explicitCookie
        }
        return cookieLookup(currentUrl)
    }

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

        val initialCookie = explicitCookie?.takeIf { it.isNotBlank() }
            ?: CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }

        // DownloadManager forwards its fixed Request headers across cross-origin redirects, so any
        // cookie-bearing download is streamed directly with per-hop cookie & referer scoping.
        if (initialCookie != null) {
            downloadWithScopedRedirects(
                context = context.applicationContext,
                initialUrl = url,
                userAgent = userAgent,
                contentDisposition = contentDisposition,
                mimeType = mimeType,
                refererUrl = refererUrl,
                explicitCookie = explicitCookie,
                listed = listed,
            )
            return
        }

        val resolvedMime = resolveMime(url, mimeType)
        val fileName = fileNameFor(url, contentDisposition, mimeType)
        val safeReferer = sanitizeReferer(refererUrl, url)

        val request = DownloadManager.Request(uri).apply {
            setTitle(fileName)
            setDescription(uri.host ?: url)
            if (!resolvedMime.isNullOrBlank()) {
                setMimeType(resolvedMime)
            }
            if (!userAgent.isNullOrBlank()) {
                addRequestHeader("User-Agent", userAgent)
            }
            if (!safeReferer.isNullOrBlank()) {
                addRequestHeader("Referer", safeReferer)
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

    private fun downloadWithScopedRedirects(
        context: Context,
        initialUrl: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        refererUrl: String?,
        explicitCookie: String?,
        listed: Boolean,
    ) {
        val initialName = fileNameFor(initialUrl, contentDisposition, mimeType)
        val initialMime = resolveMime(initialUrl, mimeType) ?: DownloadFiles.GENERIC_MIME_TYPE
        val tracker = DownloadTracker.get(context)
        val recordKey = if (listed) tracker.startLocal(DownloadTarget(initialName, initialMime)) else null
        Toast.makeText(
            context,
            context.getString(R.string.toast_download_started, initialName),
            Toast.LENGTH_SHORT,
        ).show()

        downloadExecutor.execute {
            val cookieManager = CookieManager.getInstance()
            runCatching {
                val connection = openFollowingRedirects(
                    initialUrl = initialUrl,
                    userAgent = userAgent,
                    refererUrl = refererUrl,
                    explicitCookie = explicitCookie,
                    cookieLookup = { hopUrl -> cookieManager.getCookie(hopUrl) },
                )
                try {
                    val finalUrl = connection.url.toString()
                    val headerDisp = connection.getHeaderField("Content-Disposition") ?: contentDisposition
                    val headerMime = connection.contentType?.substringBefore(';')?.trim() ?: mimeType
                    val finalName = fileNameFor(finalUrl, headerDisp, headerMime)
                    val finalMime = resolveMime(finalUrl, headerMime) ?: DownloadFiles.GENERIC_MIME_TYPE
                    val target = DownloadTarget(finalName, finalMime)
                    val pending = PendingDownload.create(context, target)
                    var totalBytes = 0L
                    runCatching {
                        connection.inputStream.use { input ->
                            val buffer = ByteArray(BUFFER_BYTES)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                pending.write(buffer, read)
                                totalBytes += read
                            }
                        }
                        val expected = connection.contentLengthLong
                        if (expected >= 0 && totalBytes != expected) {
                            throw IOException("Incomplete download: $totalBytes of $expected bytes")
                        }
                        pending.publish()
                    }.onFailure { pending.discard() }.getOrThrow()
                    recordKey?.let {
                        tracker.describeLocal(it, target, totalBytes)
                        tracker.finishLocal(it, pending.uri)
                    }
                    finalName
                } finally {
                    connection.disconnect()
                }
            }.onSuccess { savedName ->
                context.mainExecutor.execute { showSaved(context, savedName) }
            }.onFailure {
                recordKey?.let(tracker::failLocal)
                context.mainExecutor.execute { showFailed(context) }
            }
        }
    }

    private fun openFollowingRedirects(
        initialUrl: String,
        userAgent: String?,
        refererUrl: String?,
        explicitCookie: String?,
        cookieLookup: (String) -> String?,
    ): HttpURLConnection {
        var currentUrl = URL(initialUrl)
        var currentReferer = refererUrl
        repeat(MAX_REDIRECTS + 1) {
            val proto = currentUrl.protocol.lowercase()
            if (proto != "http" && proto != "https") throw IOException("Unsupported protocol: $proto")
            val urlString = currentUrl.toString()
            val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                val cookie = cookieForHop(initialUrl, urlString, explicitCookie, cookieLookup)
                if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                if (!userAgent.isNullOrBlank()) setRequestProperty("User-Agent", userAgent)
                val safeRef = sanitizeReferer(currentReferer, urlString)
                if (!safeRef.isNullOrBlank()) setRequestProperty("Referer", safeRef)
            }
            var keep = false
            try {
                val status = conn.responseCode
                if (status in 200..299) {
                    keep = true
                    return conn
                }
                if (status !in REDIRECT_CODES) throw IOException("HTTP $status")
                val location = conn.getHeaderField("Location") ?: throw IOException("Missing Location on $status")
                val nextUrl = URL(currentUrl, location)
                // Cross-origin redirect drops the previous full path via sanitizeReferer on the next hop.
                currentReferer = sanitizeReferer(currentReferer, urlString) ?: urlString
                currentUrl = nextUrl
            } finally {
                if (!keep) conn.disconnect()
            }
        }
        throw IOException("Too many redirects")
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
