package io.github.hooh24.tobira.pdf

import io.github.hooh24.tobira.browser.DownloadFiles
import java.net.URLDecoder

/** Telling PDFs apart and naming them (#116), free of Android classes. */
object PdfFiles {
    const val MIME_TYPE = "application/pdf"

    /** The signature may follow some junk, but not more than this. */
    const val SIGNATURE_RANGE = 1024

    /** File systems allow 255 bytes; the rest is for the extension and for what receiving apps add. */
    private const val MAX_SHARE_STEM_BYTES = 200

    private val PDF_TYPES = setOf(MIME_TYPE, "application/x-pdf")

    /** Types that only say "a file"; the name then decides. */
    private val GENERIC_TYPES = setOf(
        "",
        DownloadFiles.GENERIC_MIME_TYPE,
        "binary/octet-stream",
        "application/download",
        "application/x-download",
        "application/force-download",
    )
    private val SIGNATURE = "%PDF-".toByteArray(Charsets.US_ASCII)

    fun isPdf(fileName: String?, mimeType: String?): Boolean {
        val type = mimeType.orEmpty().substringBefore(';').trim().lowercase()
        return type in PDF_TYPES || (type in GENERIC_TYPES && hasPdfExtension(fileName.orEmpty().trim()))
    }

    /** Whether what a server sends for [url] is a PDF, going by its headers. */
    fun isPdfResponse(url: String, contentDisposition: String?, mimeType: String?): Boolean =
        isPdf(DownloadFiles.fileNameFromContentDisposition(contentDisposition) ?: nameInUrl(url), mimeType)

    /** The name to show and save under; always ends in .pdf. */
    fun fileName(url: String, contentDisposition: String?): String =
        withExtension(DownloadFiles.fileNameFromContentDisposition(contentDisposition) ?: nameInUrl(url))

    fun withExtension(raw: String?): String {
        val name = raw?.trim { it == '.' || it.isWhitespace() }.orEmpty().ifEmpty { "document" }
        return DownloadFiles.sanitizeFileName(if (hasPdfExtension(name)) name else "$name.pdf")
    }

    /** The name of a copy for another app. The type is told by the extension, so that is lowercase. */
    fun shareName(raw: String): String {
        val stem = withExtension(raw).dropLast(".pdf".length)
        var end = 0
        var bytes = 0
        while (end < stem.length) {
            val next = stem.offsetByCodePoints(end, 1)
            bytes += stem.substring(end, next).toByteArray().size
            if (bytes > MAX_SHARE_STEM_BYTES) break
            end = next
        }
        return stem.substring(0, end) + ".pdf"
    }

    fun hasSignature(bytes: ByteArray, count: Int): Boolean =
        (0..minOf(count, SIGNATURE_RANGE) - SIGNATURE.size).any { start ->
            SIGNATURE.indices.all { bytes[start + it] == SIGNATURE[it] }
        }

    private fun hasPdfExtension(name: String) = name.endsWith(".pdf", ignoreCase = true)

    private fun nameInUrl(url: String): String? {
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return null
        val path = url.substringBefore('#').substringBefore('?').substringAfter("://")
        val segment = path.substringAfter('/', "").substringAfterLast('/')
        // In a path, unlike in a query, "+" is a plus.
        val decoded = runCatching { URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8") }.getOrDefault(segment)
        return decoded.takeIf { it.isNotBlank() }
    }
}
