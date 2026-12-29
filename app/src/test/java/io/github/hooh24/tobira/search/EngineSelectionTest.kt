package io.github.hooh24.tobira.search

import io.github.hooh24.tobira.browser.UrlResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EngineSelectionTest {

    private val g = SearchEngine("g", "g", "Google", "https://www.google.com/search?q=%s")
    private val x = SearchEngine("x", "x", "X", "https://x.com/search?q=%s")
    private val y = SearchEngine("y", "y", "YouTube", "https://www.youtube.com/results?search_query=%s")
    private val config = SearchConfig(listOf(g, x, y), defaultId = "g")

    @Test
    fun startsOnTheDefaultEngine() {
        val selection = EngineSelection()
        assertNull(selection.picked(config))
        assertEquals(g, selection.current(config))
        assertEquals(y, selection.current(config.copy(defaultId = "y")))
    }

    @Test
    fun movesInListOrderAndWrapsAround() {
        val selection = EngineSelection()
        selection.move(config, 1)
        assertEquals(x, selection.picked(config))
        selection.move(config, 1)
        assertEquals(y, selection.picked(config))
        selection.move(config, 1)
        assertNull(selection.picked(config))
        assertEquals(g, selection.current(config))
        selection.move(config, -1)
        assertEquals(y, selection.picked(config))
    }

    @Test
    fun movesSeveralPlacesAtOnce() {
        val selection = EngineSelection()
        selection.move(config, 2)
        assertEquals(y, selection.picked(config))
        selection.move(config, 5)
        assertEquals(x, selection.picked(config))
        // All the way around.
        selection.move(config, -3)
        assertEquals(x, selection.picked(config))
    }

    @Test
    fun neighborsWrapAround() {
        val selection = EngineSelection()
        assertEquals(y, selection.neighbor(config, -1))
        assertEquals(x, selection.neighbor(config, 1))
    }

    @Test
    fun nothingToSwitchToWithOneEngineOrNone() {
        for (engines in listOf(emptyList(), listOf(g))) {
            val few = SearchConfig(engines, "g")
            val selection = EngineSelection()
            assertNull(selection.neighbor(few, 1))
            selection.move(few, 1)
            assertNull(selection.picked(few))
            assertEquals(engines.firstOrNull(), selection.current(few))
        }
    }

    @Test
    fun resetReturnsToTheDefault() {
        val selection = EngineSelection()
        selection.move(config, 1)
        selection.reset()
        assertEquals(g, selection.current(config))
    }

    @Test
    fun followsEditsMadeInTheSettings() {
        val selection = EngineSelection()
        selection.move(config, 1)

        val edited = x.copy(name = "X2", urlTemplate = "https://x.com/s?q=%s")
        assertEquals(edited, selection.picked(config.copy(engines = listOf(g, edited, y))))

        val withoutX = config.copy(engines = listOf(g, y))
        assertNull(selection.picked(withoutX))
        assertEquals(g, selection.current(withoutX))
        assertEquals(y, selection.neighbor(withoutX, 1))

        // It became the default itself.
        assertNull(selection.picked(config.copy(defaultId = "x")))
    }

    @Test
    fun returningToTheDefaultDoesNotPinIt() {
        val selection = EngineSelection()
        selection.move(config, 1)
        selection.move(config, -1)
        assertEquals(y, selection.current(config.copy(defaultId = "y")))
    }

    @Test
    fun pickedEngineSearchesEvenWhatLooksLikeAUrl() {
        assertEquals("https://x.com/search?q=example.com", UrlResolver.resolveAddressInput("example.com", config, x))
        assertEquals("https://x.com/search?q=a%20b", UrlResolver.resolveAddressInput(" a b ", config, x))
        assertNull(UrlResolver.resolveAddressInput("  ", config, x))
        assertEquals("https://example.com", UrlResolver.resolveAddressInput("example.com", config, null))
    }

    @Test
    fun uneditedUrlOpensEvenWithAPickedEngine() {
        val url = "https://example.com/a"
        assertEquals(url, UrlResolver.resolveAddressInput(url, config, x, uneditedText = url))
        assertEquals(
            "https://x.com/search?q=https%3A%2F%2Fexample.com%2Fab",
            UrlResolver.resolveAddressInput(url + "b", config, x, uneditedText = url),
        )
    }

    @Test
    fun keywordWinsOverThePickedEngine() {
        assertEquals(
            "https://www.youtube.com/results?search_query=cat",
            UrlResolver.resolveAddressInput("y cat", config, x),
        )
        assertEquals(ShortcutMatch(y, "cat"), SearchEngines.matchEngine("y cat", config.engines, x))
        // Not a keyword yet: all of it is the query.
        assertEquals(ShortcutMatch(x, "y"), SearchEngines.matchEngine("y ", config.engines, x))
        assertNull(SearchEngines.matchEngine("cat", config.engines, null))
    }

    @Test
    fun siteKeyJoinsMobileAndDesktopHosts() {
        assertEquals("youtube.com", SearchEngines.siteKey(y.urlTemplate))
        assertEquals("youtube.com", SearchEngines.siteKey("https://m.youtube.com/results?search_query=a|b"))
        assertEquals("ja.wikipedia.org", SearchEngines.siteKey("https://ja.m.wikipedia.org/wiki/A"))
        assertEquals("amazon.co.jp", SearchEngines.siteKey("https://WWW.Amazon.co.jp"))
        assertEquals("example.com", SearchEngines.siteKey("http://user:pw@example.com:8080/?q=%s"))
        // Other hosts of the same company have icons of their own.
        assertEquals("mail.google.com", SearchEngines.siteKey("https://mail.google.com/"))
        assertEquals("m.com", SearchEngines.siteKey("https://m.com/"))
    }

    @Test
    fun siteKeyRefusesWhatIsNotAWebHost() {
        assertNull(SearchEngines.siteKey("file:///sdcard/a.html"))
        assertNull(SearchEngines.siteKey("about:blank"))
        assertNull(SearchEngines.siteKey("https://%s.example.com/"))
        assertNull(SearchEngines.siteKey("https://../"))
        assertNull(SearchEngines.siteKey(""))
    }

    @Test
    fun initialComesFromTheNameOrElseTheKeyword() {
        assertEquals("Y", y.initial)
        assertEquals("k", SearchEngine("1", "key", " ", "https://e.com/?q=%s").initial)
        assertEquals("検", SearchEngine("1", "k", " 検索", "https://e.com/?q=%s").initial)
        assertEquals("\uD83D\uDD0D", SearchEngine("1", "k", "\uD83D\uDD0D find", "https://e.com/?q=%s").initial)
    }
}
