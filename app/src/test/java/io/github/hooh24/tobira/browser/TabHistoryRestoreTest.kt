package io.github.hooh24.tobira.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabHistoryRestoreTest {

    @Test
    fun restoredPageThatMatchesTheTabNeedsNoLoad() {
        assertNull(TabWebViewManager.urlToLoadAfterRestore("https://a.test/x", "https://a.test/x"))
        assertNull(TabWebViewManager.urlToLoadAfterRestore("https://a.test/", "https://a.test"))
        // Home button (#35): the tab's URL is blank while its history sits on about:blank.
        assertNull(TabWebViewManager.urlToLoadAfterRestore("about:blank", ""))
    }

    @Test
    fun tabThatHadMovedOnLoadsItsOwnUrl() {
        assertEquals(
            "https://a.test/new",
            TabWebViewManager.urlToLoadAfterRestore("https://a.test/old", "https://a.test/new"),
        )
        assertEquals(
            "https://a.test/#/new",
            TabWebViewManager.urlToLoadAfterRestore("https://a.test/#/old", "https://a.test/#/new"),
        )
        assertEquals("about:blank", TabWebViewManager.urlToLoadAfterRestore("https://a.test/", ""))
        assertEquals("https://a.test/", TabWebViewManager.urlToLoadAfterRestore("about:blank", "https://a.test/"))
    }
}
