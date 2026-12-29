package io.github.hooh24.tobira.suggest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionIndexTest {

    private fun h(url: String, title: String = "", at: Long = 0L) =
        SuggestionCandidate(url, title, SuggestionSource.HISTORY, at)

    private fun q(url: String, title: String = "") =
        SuggestionCandidate(url, title, SuggestionSource.QUICK_ACCESS)

    private fun k(url: String, title: String = "", at: Long = 0L) =
        SuggestionCandidate(url, title, SuggestionSource.EXTENSION, at)

    @Test
    fun blankInputGivesNothing() {
        val index = SuggestionIndex(listOf(h("https://example.com", "Example")))
        assertTrue(index.query("").isEmpty())
        assertTrue(index.query("   ").isEmpty())
        assertTrue(index.query("https://").isEmpty())
    }

    @Test
    fun nonMatchingCandidatesAreExcluded() {
        val index = SuggestionIndex(listOf(h("https://example.com", "Example")))
        assertTrue(index.query("zzz").isEmpty())
    }

    @Test
    fun domainPrefixBeatsTitleAndUrlContains() {
        val index = SuggestionIndex(
            listOf(
                h("https://blog.example.com/about-github", "My notes on GitHub"),
                h("https://www.github.com/", "GitHub"),
                h("https://example.org/git", "Some page"),
            ),
        )
        val rows = index.query("git")
        assertEquals("https://www.github.com/", rows.first().url)
        assertEquals(3, rows.size)
    }

    @Test
    fun rootPageBeatsDeepLinkOnSameHost() {
        val index = SuggestionIndex(
            listOf(
                h("https://github.com/ho-oh24/tobira/issues/4", "Issue 4", at = 200),
                h("https://github.com/", "GitHub", at = 100),
            ),
        )
        assertEquals("https://github.com/", index.query("gith").first().url)
    }

    @Test
    fun pathPrefixMatches() {
        val index = SuggestionIndex(
            listOf(
                h("https://github.com/", "GitHub"),
                h("https://github.com/ho-oh24/tobira", "tobira"),
            ),
        )
        val rows = index.query("github.com/ho")
        assertEquals(1, rows.size)
        assertEquals("https://github.com/ho-oh24/tobira", rows[0].url)
    }

    @Test
    fun schemeAndWwwInInputAreIgnored() {
        val index = SuggestionIndex(listOf(h("https://www.example.com/", "Example")))
        assertEquals(1, index.query("https://www.exa").size)
        assertEquals(1, index.query("EXA").size)
    }

    @Test
    fun subdomainLabelPrefixMatches() {
        val index = SuggestionIndex(
            listOf(
                h("https://mail.google.com/", "Inbox"),
                h("https://example.com/googled", "x"),
            ),
        )
        val rows = index.query("goo")
        assertEquals("https://mail.google.com/", rows.first().url)
    }

    @Test
    fun titleSubstringMatchesJapanese() {
        val index = SuggestionIndex(listOf(k("https://example.jp/a", "東京の天気")))
        val rows = index.query("天気")
        assertEquals(1, rows.size)
        assertEquals(SuggestionSource.EXTENSION, rows[0].source)
    }

    @Test
    fun duplicatesAcrossSourcesCollapseKeepingBestAndTitle() {
        val index = SuggestionIndex(
            listOf(
                h("https://example.com", "https://example.com"),
                q("https://www.example.com/", ""),
                k("http://example.com/", "Example Domain"),
            ),
        )
        val rows = index.query("exam")
        assertEquals(1, rows.size)
        assertEquals(SuggestionSource.QUICK_ACCESS, rows[0].source)
        assertEquals("Example Domain", rows[0].title)
    }

    @Test
    fun recencyBreaksTies() {
        val index = SuggestionIndex(
            listOf(
                h("https://a.test/x", "foo", at = 1),
                h("https://b.test/x", "foo", at = 2),
            ),
        )
        assertEquals("https://b.test/x", index.query("foo").first().url)
    }

    @Test
    fun multiTokenRequiresAllTokens() {
        val index = SuggestionIndex(
            listOf(
                h("https://github.com/ho-oh24/tobira", "tobira repo"),
                h("https://github.com/other/thing", "thing"),
            ),
        )
        val rows = index.query("github tobira")
        assertEquals(1, rows.size)
        assertEquals("https://github.com/ho-oh24/tobira", rows[0].url)
    }

    @Test
    fun limitIsRespected() {
        val index = SuggestionIndex((1..20).map { h("https://site$it.test/", "Site $it") })
        assertEquals(SuggestionIndex.DEFAULT_LIMIT, index.query("site").size)
        assertEquals(3, index.query("site", limit = 3).size)
    }
}
