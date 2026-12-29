package io.github.hooh24.tobira.search

import io.github.hooh24.tobira.browser.UrlResolver
import io.github.hooh24.tobira.storage.SearchEngineStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEnginesTest {

    private val x = SearchEngine("x", "x", "X", "https://x.com/search?q=%s")
    private val wiki = SearchEngine("w", "Wiki", "", "https://ja.wikipedia.org/wiki/%s")
    private val engines = listOf(x, wiki)

    @Test
    fun matchesKeywordWithHalfAndFullWidthSpace() {
        val half = SearchEngines.matchShortcut("x kotlin", engines)!!
        assertEquals(x, half.engine)
        assertEquals("kotlin", half.query)

        val full = SearchEngines.matchShortcut("x\u3000天気 東京", engines)!!
        assertEquals("天気 東京", full.query)
        assertEquals("https://x.com/search?q=%E5%A4%A9%E6%B0%97%20%E6%9D%B1%E4%BA%AC", full.url)
    }

    @Test
    fun keywordIsCaseInsensitive() {
        assertEquals(wiki, SearchEngines.matchShortcut("wiki Android", engines)!!.engine)
        assertEquals(wiki, SearchEngines.matchShortcut("  WIKI Android", engines)!!.engine)
    }

    @Test
    fun noMatchCases() {
        assertNull(SearchEngines.matchShortcut("x", engines))
        assertNull(SearchEngines.matchShortcut("x   ", engines))
        assertNull(SearchEngines.matchShortcut("x.com", engines))
        assertNull(SearchEngines.matchShortcut("xx kotlin", engines))
        assertNull(SearchEngines.matchShortcut("kotlin x", engines))
        assertNull(SearchEngines.matchShortcut("x kotlin", emptyList()))
    }

    @Test
    fun fillTemplateEncodesQuery() {
        assertEquals(
            "https://ja.wikipedia.org/wiki/a%20b%26c",
            SearchEngines.fillTemplate(wiki.urlTemplate, "a b&c"),
        )
        // Other %-sequences in the template are left alone.
        assertEquals(
            "https://e.com/?x=%E3%81%82&q=q",
            SearchEngines.fillTemplate("https://e.com/?x=%E3%81%82&q=%s", "q"),
        )
        assertEquals("https://e.com/?q=q", SearchEngines.fillTemplate("https://e.com/?q=", "q"))
    }

    @Test
    fun resolveAddressInputUsesShortcutThenDefault() {
        val config = SearchConfig(engines, defaultId = "w")
        assertEquals("https://x.com/search?q=hello", UrlResolver.resolveAddressInput("x hello", config))
        assertEquals("https://ja.wikipedia.org/wiki/hello", UrlResolver.resolveAddressInput("hello", config))
        assertEquals("https://example.com", UrlResolver.resolveAddressInput("example.com", config))
        // No engines at all: built-in fallback.
        assertEquals(
            "https://www.google.com/search?q=hello",
            UrlResolver.resolveAddressInput("hello", SearchConfig(emptyList(), null)),
        )
    }

    @Test
    fun defaultEngineFallsBackToFirst() {
        assertEquals(x, SearchConfig(engines, "missing").defaultEngine)
        assertEquals(wiki, SearchConfig(engines, "w").defaultEngine)
        assertNull(SearchConfig(emptyList(), "w").defaultEngine)
    }

    @Test
    fun validation() {
        assertTrue(SearchEngines.isValidKeyword("g"))
        assertFalse(SearchEngines.isValidKeyword(""))
        assertFalse(SearchEngines.isValidKeyword("a b"))
        assertTrue(SearchEngines.isValidTemplate("https://e.com/?q=%s"))
        assertFalse(SearchEngines.isValidTemplate("https://e.com/?q="))
        assertFalse(SearchEngines.isValidTemplate("e.com/?q=%s"))
    }

    @Test
    fun storeRoundTrip() {
        val config = SearchConfig(engines, "w")
        assertEquals(config, SearchEngineStore.decode(SearchEngineStore.encode(config)))
        assertEquals(
            SearchEngines.DEFAULT_CONFIG,
            SearchEngineStore.decode(SearchEngineStore.encode(SearchEngines.DEFAULT_CONFIG)),
        )
    }

    @Test
    fun decodeDropsInvalidEntries() {
        val json = """
            {"engines":[
              {"id":"a","keyword":"a","name":"A","url":"https://a/?q=%s"},
              {"id":"a","keyword":"b","name":"dup id","url":"https://b/?q=%s"},
              {"id":"c","keyword":"","name":"no kw","url":"https://c/?q=%s"},
              {"id":"d","keyword":"d d","name":"space","url":"https://d/?q=%s"}
            ]}
        """.trimIndent()
        val config = SearchEngineStore.decode(json)
        assertEquals(listOf("a"), config.engines.map { it.id })
        assertNull(config.defaultId)
    }
}
