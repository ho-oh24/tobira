package io.github.hooh24.tobira.bookmarks

import io.github.hooh24.tobira.model.BookmarkItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset

class BookmarkHtmlTest {

    private fun parseOne(html: String): Bookmark = BookmarkHtml.parse(html).single()

    @Test
    fun readsNestedFolders() {
        val bookmarks = BookmarkHtml.parse(
            """
            <!DOCTYPE NETSCAPE-Bookmark-file-1>
            <!-- <DT><A HREF="https://comment.test/">no</A> -->
            <META HTTP-EQUIV="Content-Type" CONTENT="text/html; charset=UTF-8">
            <TITLE>Bookmarks</TITLE>
            <H1>Bookmarks</H1>
            <DL><p>
                <DT><H3 ADD_DATE="1700000000" PERSONAL_TOOLBAR_FOLDER="true">ブックマーク バー</H3>
                <DL><p>
                    <DT><A HREF="https://a.test/" ADD_DATE="1700000001">A</A>
                    <DD>description
                    <DT><H3>空</H3>
                    <DL><p>
                    </DL><p>
                    <DT><H3>内側</H3>
                    <DL><p>
                        <DT><A HREF="https://b.test/">B</A>
                    </DL><p>
                    <HR>
                    <DT><A HREF="https://c.test/">C</A>
                </DL><p>
                <DT><A HREF="https://d.test/">D</A>
            </DL><p>
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                Bookmark("https://a.test/", "A", 1_700_000_001_000, listOf("ブックマーク バー")),
                Bookmark("https://b.test/", "B", null, listOf("ブックマーク バー", "内側")),
                Bookmark("https://c.test/", "C", null, listOf("ブックマーク バー")),
                Bookmark("https://d.test/", "D", null, emptyList()),
            ),
            bookmarks,
        )
    }

    @Test
    fun readsLinksThatAreNotClosed() {
        val bookmarks = BookmarkHtml.parse("<dl><dt><a href='https://a.test/'>A<dt><a href=https://b.test/>B</dl>")
        assertEquals(listOf("https://a.test/" to "A", "https://b.test/" to "B"), bookmarks.map { it.url to it.title })
        assertEquals("C", parseOne("<DT><A HREF=\"https://c.test/\">C").title)
    }

    @Test
    fun decodesEntitiesOnce() {
        val bookmark = parseOne("<A HREF=\"https://a.test/?a=1&amp;b=2&lt=3\">&lt;b&gt; &amp;amp; &quot;&#39;&#x3042;&#128512;&unknown;</A>")
        assertEquals("https://a.test/?a=1&b=2&lt=3", bookmark.url)
        assertEquals("<b> &amp; \"'あ😀&unknown;", bookmark.title)
    }

    @Test
    fun keepsTextThatOnlyLooksLikeTags() {
        assertEquals("1 < 2 > 0 & bold", parseOne("<A HREF=\"https://a.test/\">1 < 2 > 0 &\n  <b>bold</b></A>").title)
    }

    @Test
    fun skipsLongIconsAndOddAttributes() {
        val icon = "data:image/png;base64," + "A".repeat(500_000)
        val bookmark = parseOne("<A ICON=\"$icon\" DATA-HREF=\"x\" LAST_CHARSET NOTE=\"a > b\" HREF = \"https://a.test/\">A</A>")
        assertEquals("https://a.test/", bookmark.url)
        assertEquals("A", bookmark.title)
    }

    @Test
    fun survivesBrokenFiles() {
        assertEquals(emptyList<Bookmark>(), BookmarkHtml.parse(""))
        assertEquals(emptyList<Bookmark>(), BookmarkHtml.parse("</DL></DL><H3>x<"))
        assertEquals("https://a.test/", parseOne("</DL><A HREF=\"https://a.test/\" ADD_DATE=\"x").url)
        // A quote that never ends only costs its own tag.
        assertEquals("B", BookmarkHtml.parse("<A HREF=\"https://a.test/>A</A><A HREF='https://b.test/'>B</A>").last().title)
    }

    @Test(timeout = 10_000)
    fun readsLargeAndDeepFilesInTime() {
        val icon = "A".repeat(2_000)
        val many = (0 until 5_000).joinToString("\n") { "<DT><A HREF=\"https://a.test/$it\" ICON=\"$icon\">$it</A>" }
        assertEquals(5_000, BookmarkHtml.parse(many).size)
        val deep = "<DT><H3>f</H3><DL><p>".repeat(100_000) + "<A HREF=\"https://a.test/\">A</A>"
        assertEquals(32, parseOne(deep).folder.size)
        BookmarkHtml.parse("<!--".repeat(500_000))
        BookmarkHtml.parse("<a href=\"".repeat(500_000) + "'")
        BookmarkHtml.parse("<a href=".repeat(500_000))
        BookmarkHtml.parse("<".repeat(1_000_000))
    }

    @Test
    fun readsDatesInOtherUnits() {
        fun date(value: String) = parseOne("<A HREF=\"https://a.test/\" ADD_DATE=\"$value\">A</A>").addedAt
        assertEquals(1_700_000_000_000, date("1700000000"))
        assertEquals(1_700_000_000_123, date("1700000000123"))
        assertEquals(1_700_000_000_123, date("1700000000123456"))
        assertEquals(null, date("-1"))
        assertEquals(null, date("yesterday"))
    }

    @Test
    fun readsEncodings() {
        fun read(text: String, charset: Charset) = BookmarkHtml.read(text.toByteArray(charset).inputStream())
        assertEquals("日本語", read("日本語", Charsets.UTF_8))
        assertEquals("日本語", read("\uFEFF日本語", Charsets.UTF_8))
        val sjis = "<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=Shift_JIS\">日本語"
        assertEquals(sjis, read(sjis, Charset.forName("Shift_JIS")))
        val unknown = "<meta charset=\"nonsense\">日本語"
        assertEquals(unknown, read(unknown, Charsets.UTF_8))
    }

    @Test
    fun refusesHugeFiles() {
        val endless = object : InputStream() {
            override fun read(): Int = 'a'.code
            override fun read(b: ByteArray, off: Int, len: Int): Int = len
        }
        assertThrows(IOException::class.java) { BookmarkHtml.read(endless) }
    }

    @Test
    fun readsBackWhatItWrote() {
        val items = listOf(
            BookmarkItem("https://a.test/?q=1&amp;x=\"<'>&lt;&y=日本", "<b>\"A\" & 'B'</b> &amp; 😀", 1_700_000_000_000),
            BookmarkItem("https://b.test/#x", "", 0),
            BookmarkItem("http://c.test/", "  前後の空白\n改行　", 1_600_000_000_000),
        )
        val html = BookmarkHtml.read(BookmarkHtml.write(items, "Bar").toByteArray(Charsets.UTF_8).inputStream())
        val source = BookmarkImport.of(BookmarkHtml.parse(html), emptySet(), now = 1_800_000_000_000)
        assertEquals(items, source.folders.single().items)
        assertEquals(0, source.duplicates + source.unsupported)
    }

    @Test
    fun writesPinnedOnesIntoTheBookmarksBar() {
        val html = BookmarkHtml.write(
            listOf(
                BookmarkItem("https://a.test/", "A", 0),
                BookmarkItem("https://b.test/", "B", 0, pinned = true),
            ),
            "バー <1>",
        )
        assertEquals(
            listOf("https://b.test/" to listOf("バー <1>"), "https://a.test/" to emptyList()),
            BookmarkHtml.parse(html).map { it.url to it.folder },
        )
        // Importing never fills the new tab page.
        val source = BookmarkImport.of(BookmarkHtml.parse(html), emptySet(), now = 1)
        assertEquals(emptyList<BookmarkItem>(), source.folders.flatMap { it.items }.filter { it.pinned })
    }
}
