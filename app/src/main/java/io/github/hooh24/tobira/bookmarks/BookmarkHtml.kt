package io.github.hooh24.tobira.bookmarks

import io.github.hooh24.tobira.model.BookmarkItem
import io.github.hooh24.tobira.storage.readUpTo
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset

/** A link in a bookmark file; [folder] names the folders around it, outermost first. */
data class Bookmark(
    val url: String,
    val title: String,
    /** In milliseconds; null when the file does not say. */
    val addedAt: Long?,
    val folder: List<String>,
)

/**
 * The bookmark file browsers exchange (#89), "Netscape Bookmark File". It looks like HTML, but
 * `DT` and `P` are never closed, and everything of interest is in `H3` (a folder's name, before
 * the `DL` with its contents) and `A`. Files are untrusted: reading is linear and never recurses.
 */
object BookmarkHtml {
    /** Icons are inside the file, so thousands of bookmarks take many megabytes. */
    const val MAX_BYTES = 32 * 1024 * 1024

    private const val MAX_TITLE = 1_000
    private const val MAX_FOLDER_NAME = 200
    /** Folders deeper than this count as part of the one around them. */
    private const val MAX_FOLDER_DEPTH = 32

    // --- Writing ------------------------------------------------------------------------------

    /** The pinned ones go into a folder named [barName], which browsers take for their bookmarks bar. */
    fun write(items: List<BookmarkItem>, barName: String): String = buildString {
        append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        append("<!-- This is an automatically generated file. -->\n")
        append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        val (pinned, others) = items.partition { it.pinned }
        if (pinned.isNotEmpty()) {
            append("    <DT><H3 PERSONAL_TOOLBAR_FOLDER=\"true\">").append(escape(barName)).append("</H3>\n")
            append("    <DL><p>\n")
            writeLinks(pinned, "        ")
            append("    </DL><p>\n")
        }
        writeLinks(others, "    ")
        append("</DL><p>\n")
    }

    private fun StringBuilder.writeLinks(items: List<BookmarkItem>, indent: String) {
        for (item in items) {
            append(indent).append("<DT><A HREF=\"").append(escape(item.url))
            append("\" ADD_DATE=\"").append(item.createdAt.coerceAtLeast(0) / 1000).append("\">")
            append(escape(item.title)).append("</A>\n")
        }
    }

    private fun escape(text: String): String = buildString(text.length) {
        val first = text.indexOfFirst { !it.isWhitespace() }
        val last = text.indexOfLast { !it.isWhitespace() }
        text.forEachIndexed { i, c ->
            when {
                c == '&' -> append("&amp;")
                c == '<' -> append("&lt;")
                c == '>' -> append("&gt;")
                c == '"' -> append("&quot;")
                c == '\'' -> append("&#39;")
                // Readers drop these when they are written as they are.
                c == '\n' || c == '\r' || c.isWhitespace() && (i < first || i > last) ->
                    append("&#").append(c.code).append(';')
                else -> append(c)
            }
        }
    }

    // --- Reading ------------------------------------------------------------------------------

    /** Reads at most [MAX_BYTES], as UTF-8 unless the file names another encoding. */
    fun read(input: InputStream): String {
        val bytes = input.readUpTo(MAX_BYTES + 1)
        if (bytes.size > MAX_BYTES) throw IOException("too large")
        if (UTF8_BOM.indices.all { bytes.getOrNull(it) == UTF8_BOM[it] }) {
            return String(bytes, UTF8_BOM.size, bytes.size - UTF8_BOM.size, Charsets.UTF_8)
        }
        val head = String(bytes, 0, minOf(bytes.size, HEAD_BYTES), Charsets.ISO_8859_1)
        val charset = CHARSET.find(head)?.let { runCatching { Charset.forName(it.groupValues[1]) }.getOrNull() }
        return String(bytes, charset ?: Charsets.UTF_8)
    }

    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private const val HEAD_BYTES = 1024
    private val CHARSET = Regex("<meta\\s[^>]*charset\\s*=\\s*[\"']?([\\w.:-]+)", RegexOption.IGNORE_CASE)

    /** Every link in [html] in order, whatever its scheme. */
    fun parse(html: String): List<Bookmark> = Parser(html).run()

    private class Parser(private val html: String) {
        private val bookmarks = mutableListOf<Bookmark>()

        /** Paths of the open `DL`s. */
        private val folders = ArrayDeque<List<String>>()

        /** The `H3` whose `DL` has not come yet. */
        private var nextFolder: String? = null

        /** Collects the text of the open `A` or `H3`. */
        private var text: StringBuilder? = null
        private var href: String? = null
        private var addDate: String? = null

        fun run(): List<Bookmark> {
            var pos = 0
            while (pos < html.length) {
                val tag = html.indexOf('<', pos).let { if (it < 0) html.length else it }
                text?.append(html, pos, tag)
                if (tag == html.length) break
                pos = when {
                    html.startsWith("<!--", tag) -> after("-->", tag + 4)
                    html.startsWith("<!", tag) || html.startsWith("<?", tag) -> after(">", tag + 2)
                    startsName(tag + 1) || html.startsWith("</", tag) && startsName(tag + 2) -> readTag(tag + 1)
                    else -> {
                        text?.append('<')
                        tag + 1
                    }
                }
            }
            endText()
            return bookmarks
        }

        private fun after(end: String, from: Int): Int =
            html.indexOf(end, from).let { if (it < 0) html.length else it + end.length }

        private fun startsName(pos: Int): Boolean = pos < html.length && html[pos].isAsciiLetter()

        /** Handles the tag whose name, or slash, is at [start]; returns where it ends. */
        private fun readTag(start: Int): Int {
            var pos = start + 1
            while (pos < html.length && (html[pos].isAsciiLetter() || html[pos] in '0'..'9')) pos++
            val name = html.substring(start, pos).lowercase()
            if (name in BLOCK_TAGS) endText()

            var href: String? = null
            var addDate: String? = null
            while (pos < html.length && html[pos] != '>') {
                if (html[pos].isWhitespace() || html[pos] == '/' || html[pos] == '=') {
                    pos++
                    continue
                }
                val nameStart = pos
                while (pos < html.length && !html[pos].isWhitespace() && html[pos] !in "=>/") pos++
                val nameEnd = pos
                var next = pos
                while (next < html.length && html[next].isWhitespace()) next++
                if (next >= html.length || html[next] != '=') continue
                next++
                while (next < html.length && html[next].isWhitespace()) next++
                val quote = html.getOrNull(next)
                var valueStart = next
                val closing = if (quote == '"' || quote == '\'') html.indexOf(quote, next + 1) else -1
                if (closing >= 0) {
                    valueStart = next + 1
                    pos = closing + 1
                } else {
                    pos = next
                    while (pos < html.length && !html[pos].isWhitespace() && html[pos] != '>') pos++
                }
                // Only what is needed is copied: an icon's data URI can be very long.
                val valueEnd = if (closing >= 0) closing else pos
                if (name == "a") {
                    val length = nameEnd - nameStart
                    if (length == 4 && html.startsWith("href", nameStart, ignoreCase = true)) {
                        href = html.substring(valueStart, valueEnd)
                    } else if (length == 8 && html.startsWith("add_date", nameStart, ignoreCase = true)) {
                        addDate = html.substring(valueStart, valueEnd)
                    }
                }
            }
            onTag(name, href, addDate)
            return minOf(pos + 1, html.length)
        }

        private fun onTag(name: String, href: String?, addDate: String?) {
            when (name) {
                "a" -> {
                    nextFolder = null
                    this.href = href.orEmpty()
                    this.addDate = addDate
                    text = StringBuilder()
                }
                "h3" -> text = StringBuilder()
                "dl" -> {
                    val parent = folders.lastOrNull().orEmpty()
                    val folder = nextFolder?.takeIf { it.isNotEmpty() && parent.size < MAX_FOLDER_DEPTH }
                    folders.addLast(if (folder == null) parent else parent + folder)
                    nextFolder = null
                }
                "/dl" -> {
                    nextFolder = null
                    folders.removeLastOrNull()
                }
            }
        }

        /** Ends the open `A` or `H3`, with or without its closing tag. */
        private fun endText() {
            val collected = text?.toString() ?: return
            text = null
            val title = unescape(collected.trim().replace(LINE_BREAK, " "))
            val href = href
            if (href == null) {
                nextFolder = title.trim().take(MAX_FOLDER_NAME)
                return
            }
            this.href = null
            bookmarks += Bookmark(
                url = unescape(href.trim()),
                title = title.take(MAX_TITLE),
                addedAt = addDate?.trim()?.toLongOrNull()?.let { toMillis(it) },
                folder = folders.lastOrNull().orEmpty(),
            )
        }
    }

    /** Files give seconds, but some browsers wrote milli- or microseconds. */
    private fun toMillis(time: Long): Long? = when {
        time < 0 -> null
        time < 100_000_000_000 -> time * 1000
        time < 100_000_000_000_000 -> time
        else -> time / 1000
    }

    /** Only with a semicolon: URLs in these files often have a bare `&`. */
    private fun unescape(text: String): String {
        if ('&' !in text) return text
        return ENTITY.replace(text) { match ->
            val name = match.groupValues[1]
            val character = when {
                name.startsWith("#x", ignoreCase = true) -> codePoint(name.drop(2).toIntOrNull(16))
                name.startsWith("#") -> codePoint(name.drop(1).toIntOrNull())
                else -> NAMED[name.lowercase()]
            }
            character ?: match.value
        }
    }

    private fun codePoint(code: Int?): String? =
        code?.takeIf { it in 1..0x10FFFF && it !in 0xD800..0xDFFF }?.let { String(Character.toChars(it)) }

    private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

    private val BLOCK_TAGS = setOf("a", "/a", "h3", "/h3", "dl", "/dl", "dt", "/dt", "dd", "h1", "hr")
    private val LINE_BREAK = Regex("[ \\t]*[\\r\\n]\\s*")
    private val ENTITY = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,4});")
    private val NAMED = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0")
}
