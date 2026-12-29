package io.github.hooh24.tobira.pdf

import io.github.hooh24.tobira.browser.DownloadFiles
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

class HttpStatusException(val status: Int) : IOException("HTTP $status")

/** The answer is something else, such as the sign-in page of a site whose session is over. */
class NotPdfException : IOException("Not a PDF")

/**
 * Fetches one PDF with the headers a download gets. Redirects are followed here rather than by
 * HttpURLConnection, so that each address only receives the cookies that belong to it.
 */
class PdfFetcher(private val cookieFor: (url: String) -> String?) {

    @Volatile
    private var canceled = false

    @Volatile
    private var connection: HttpURLConnection? = null

    /** [onProgress] gets a total of -1 while the size is unknown. */
    fun fetch(request: PdfRequest, output: OutputStream, onProgress: (received: Long, total: Long) -> Unit) {
        if (request.url.startsWith("data:", ignoreCase = true)) {
            val bytes = try {
                DownloadFiles.parseDataUrl(request.url).bytes
            } catch (e: IllegalArgumentException) {
                throw IOException(e)
            }
            copy(bytes.inputStream(), bytes.size.toLong(), output, onProgress)
            return
        }
        val opened = connect(request)
        try {
            opened.inputStream.use { copy(it, opened.contentLengthLong, output, onProgress) }
        } finally {
            opened.disconnect()
        }
    }

    /** Makes [fetch] fail soon. Not on the main thread, as it may touch the network. */
    fun cancel() {
        canceled = true
        connection?.disconnect()
    }

    private fun connect(request: PdfRequest): HttpURLConnection {
        var url = URL(request.url)
        var cookie = request.cookie ?: cookieFor(request.url)
        repeat(MAX_REDIRECTS + 1) {
            if (url.protocol != "http" && url.protocol != "https") throw IOException("Unsupported ${url.protocol}")
            val current = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "${PdfFiles.MIME_TYPE},*/*;q=0.8")
                // Keeps Content-Length, for the progress.
                setRequestProperty("Accept-Encoding", "identity")
                if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                if (!request.userAgent.isNullOrBlank()) setRequestProperty("User-Agent", request.userAgent)
                if (!request.refererUrl.isNullOrBlank()) {
                    setRequestProperty("Referer", request.refererUrl.substringBefore('#'))
                }
            }
            connection = current
            if (canceled) throw IOException("Canceled")
            var keep = false
            try {
                val status = current.responseCode
                if (status == HttpURLConnection.HTTP_OK) {
                    keep = true
                    return current
                }
                if (status !in REDIRECTS) throw HttpStatusException(status)
                val location = current.getHeaderField("Location") ?: throw HttpStatusException(status)
                url = URL(url, location)
                cookie = cookieFor(url.toString())
            } finally {
                if (!keep) current.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private fun copy(input: InputStream, total: Long, output: OutputStream, onProgress: (Long, Long) -> Unit) {
        val buffer = ByteArray(BUFFER_BYTES)
        var filled = 0
        while (filled < PdfFiles.SIGNATURE_RANGE) {
            val read = input.read(buffer, filled, buffer.size - filled)
            if (read < 0) break
            filled += read
        }
        if (!PdfFiles.hasSignature(buffer, filled)) throw NotPdfException()
        var received = 0L
        while (filled >= 0) {
            if (canceled) throw IOException("Canceled")
            output.write(buffer, 0, filled)
            received += filled
            onProgress(received, total)
            filled = input.read(buffer)
        }
        // Not every implementation of HttpURLConnection notices.
        if (total >= 0 && received != total) throw IOException("Got $received of $total bytes")
    }

    private companion object {
        const val MAX_REDIRECTS = 20
        const val TIMEOUT_MS = 30_000
        const val BUFFER_BYTES = 64 * 1024
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
