package io.github.hooh24.tobira.browser

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Base64

/** The platform's MIME table, behind an interface so naming can be tested without Android. */
interface MimeLookup {
    fun extensionFor(mimeType: String): String?
    fun mimeTypeFor(extension: String): String?
}

/** The name and type a file is saved under; [mimeType] always agrees with the name's extension. */
data class DownloadTarget(val fileName: String, val mimeType: String)

class DataUrl(val mimeType: String?, val bytes: ByteArray)

/** Naming and decoding of downloads, free of Android classes. */
object DownloadFiles {
    const val GENERIC_MIME_TYPE = "application/octet-stream"

    private const val MAX_STEM_BYTES = 200

    /** Path separators and reserved characters, plus control and bidi ones that can disguise a name. */
    private val UNSAFE_CHARS =
        Regex("[\\\\/:*?\"<>|\\x00-\\x1F\\x7F\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")

    /** Needs a letter, so that "report 2026.12" does not count as having an extension. */
    private val EXTENSION = Regex("(?=.*[A-Za-z])[A-Za-z0-9_-]{1,16}")
    private val MIME_TYPE = Regex("[^\\s/]+/[^\\s/]+")
    private val EXTENDED_FILE_NAME =
        Regex("""(?:^|[;\s])filename\*\s*=\s*([\w-]+)'[^']*'([^;\s]+)""", RegexOption.IGNORE_CASE)
    private val PLAIN_FILE_NAME =
        Regex("""(?:^|[;\s])filename\s*=\s*(?:"((?:\\.|[^"\\])*)"|([^;"]+))""", RegexOption.IGNORE_CASE)
    private val QUOTED_PAIR = Regex("""\\(.)""")

    fun sanitizeFileName(raw: String, nowMillis: Long = System.currentTimeMillis()): String =
        raw.replace(UNSAFE_CHARS, "_").ifBlank { "download_$nowMillis" }

    /** The file name in a Content-Disposition header, not yet sanitized. */
    fun fileNameFromContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        EXTENDED_FILE_NAME.find(header)?.let { match ->
            val charset = runCatching { Charset.forName(match.groupValues[1]) }.getOrNull()
            if (charset != null) return String(percentDecode(match.groupValues[2]), charset)
        }
        val match = PLAIN_FILE_NAME.find(header) ?: return null
        val quoted = match.groupValues[1].replace(QUOTED_PAIR, "$1")
        return quoted.ifBlank { match.groupValues[2].trim() }.takeIf { it.isNotBlank() }
    }

    /**
     * Picks the name to save under. An extension in [suggestedName] is kept as is, because pages
     * often label a .csv as text/plain; the type then follows the extension, since MediaStore
     * appends another one when the two disagree. Otherwise the first specific type in [mimeTypes]
     * gives the extension.
     */
    fun resolveTarget(
        suggestedName: String?,
        mimeTypes: List<String?>,
        nowMillis: Long,
        lookup: MimeLookup,
    ): DownloadTarget {
        val mimeType = mimeTypes.firstNotNullOfOrNull { normalizeMimeType(it) }
        val name = suggestedName
            ?.takeIf { it.isNotBlank() }
            ?.let { sanitizeFileName(it, nowMillis) }
            ?.trim { it == '.' || it.isWhitespace() }
            ?.takeIf { it.isNotEmpty() }
        val ownExtension = name?.substringAfterLast('.', "")?.takeIf { EXTENSION.matches(it) }
        val stem = when {
            name == null -> "tobira_$nowMillis"
            ownExtension != null -> name.substringBeforeLast('.')
            else -> name
        }
        val extension = ownExtension
            ?: mimeType?.let { lookup.extensionFor(it) }
            ?: "bin".takeIf { name == null }
        val suffix = if (extension != null) ".$extension" else ""
        return DownloadTarget(
            fileName = truncateUtf8(stem, MAX_STEM_BYTES) + suffix,
            mimeType = extension?.let { lookup.mimeTypeFor(it.lowercase()) } ?: GENERIC_MIME_TYPE,
        )
    }

    /** The type to open [fileName] as; servers often send a generic one, and then the name decides. */
    fun typeForOpening(fileName: String, mimeType: String, lookup: MimeLookup): String =
        normalizeMimeType(mimeType)
            ?: lookup.mimeTypeFor(fileName.substringAfterLast('.', "").lowercase())
            ?: GENERIC_MIME_TYPE

    /** @throws IllegalArgumentException if [url] is not a well-formed data: URL. */
    fun parseDataUrl(url: String): DataUrl {
        require(url.startsWith("data:", ignoreCase = true)) { "Not a data: URL" }
        val comma = url.indexOf(',')
        require(comma >= 0) { "data: URL without a payload" }
        val header = url.substring("data:".length, comma)
        val payload = percentDecode(url.substring(comma + 1))
        val isBase64 = header.substringAfterLast(';', "").trim().equals("base64", ignoreCase = true)
        return DataUrl(
            mimeType = header.substringBefore(';').trim().takeIf { it.isNotEmpty() },
            bytes = if (isBase64) decodeBase64(String(payload, Charsets.ISO_8859_1)) else payload,
        )
    }

    /** @throws IllegalArgumentException if [text] is not Base64; whitespace is ignored. */
    fun decodeBase64(text: String): ByteArray {
        val compact = if (text.any { it.isWhitespace() }) text.filterNot { it.isWhitespace() } else text
        return Base64.getDecoder().decode(compact)
    }

    /** Null for missing, malformed and generic types: none of them says what the file is. */
    private fun normalizeMimeType(raw: String?): String? =
        raw?.substringBefore(';')?.trim()?.lowercase()
            ?.takeIf { MIME_TYPE.matches(it) && it != GENERIC_MIME_TYPE }

    /** To bytes, not text, so binary payloads survive. A stray "%" is kept; "+" is not a space. */
    private fun percentDecode(text: String): ByteArray {
        val input = text.toByteArray(Charsets.UTF_8)
        if ('%' !in text) return input
        val out = ByteArrayOutputStream(input.size)
        var i = 0
        while (i < input.size) {
            val high = if (input[i] == '%'.code.toByte()) hexDigit(input, i + 1) else -1
            val low = if (high >= 0) hexDigit(input, i + 2) else -1
            if (low >= 0) {
                out.write(high * 16 + low)
                i += 3
            } else {
                out.write(input[i].toInt())
                i++
            }
        }
        return out.toByteArray()
    }

    private fun hexDigit(bytes: ByteArray, index: Int): Int =
        if (index < bytes.size) Character.digit(bytes[index].toInt(), 16) else -1

    /** File systems limit names in bytes; never cuts a surrogate pair in half. */
    private fun truncateUtf8(text: String, maxBytes: Int): String {
        var result = text.take(maxBytes)
        while (result.toByteArray(Charsets.UTF_8).size > maxBytes) result = result.dropLast(1)
        if (result.length < text.length && result.last().isHighSurrogate()) result = result.dropLast(1)
        return result
    }
}
