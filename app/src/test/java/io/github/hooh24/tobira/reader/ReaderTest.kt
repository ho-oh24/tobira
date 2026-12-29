package io.github.hooh24.tobira.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTest {
    private val colors = ReaderHtml.Colors("#000000", "#111111", "#222222", "#333333", "#444444", "#555555")

    private fun parse(json: String?) = ReaderArticle.parse(json, "https://a.test/x", "Page title", null)

    @Test
    fun readsTheScriptsResult() {
        val article = parse(
            """{"title":"T","byline":null,"siteName":"S","lang":"ja","dir":"rtl","length":500,"content":"<p>x</p>"}""",
        )!!
        assertEquals("T", article.title)
        assertNull(article.byline)
        assertEquals("S", article.siteName)
        assertEquals("ja", article.language)
        assertTrue(article.rightToLeft)
        assertEquals("<p>x</p>", article.content)
    }

    @Test
    fun missingPartsAreFilledInOrLeftOut() {
        val article = parse("""{"title":"","lang":"\"><script>","length":100,"content":"<p>x</p>"}""")!!
        assertEquals("Page title", article.title)
        assertNull(article.language)
        assertFalse(article.rightToLeft)
    }

    @Test
    fun aPageWithoutAnArticleGivesNone() {
        for (result in listOf(null, "", "null", "\"text\"", "{}", """{"length":500,"content":""}""", """{"length":99,"content":"x"}""")) {
            assertNull(result, parse(result))
        }
    }

    @Test
    fun onlyTheContentIsHtml() {
        val article = parse("""{"title":"<script>1</script>","byline":"\"&","length":500,"content":"<p>text</p>"}""")!!
        val html = ReaderHtml.build(article, colors)
        assertFalse("<script" in html)
        assertTrue("&lt;script&gt;1&lt;/script&gt;" in html)
        assertTrue("&quot;&amp;" in html)
        assertTrue("<main><p>text</p></main>" in html.replace(Regex("\\s*<main>\\s*"), "<main>"))
        assertTrue("default-src 'none'" in html)
        assertFalse("script-src" in html)
    }

    @Test
    fun colorsAreCss() {
        assertEquals("#0A0B0C", ReaderHtml.color(0xFF0A0B0C.toInt()))
    }
}
