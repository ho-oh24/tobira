package io.github.hooh24.tobira.storage

import io.github.hooh24.tobira.model.PageTitle
import org.junit.Assert.assertEquals
import org.junit.Test

class PageTitleTest {

    @Test
    fun clean_dropsStringifiedMissingValues() {
        assertEquals("", PageTitle.clean(null))
        assertEquals("", PageTitle.clean("  "))
        assertEquals("", PageTitle.clean("false"))
        assertEquals("", PageTitle.clean(" undefined "))
    }

    @Test
    fun clean_keepsRealTitles() {
        assertEquals("True or false?", PageTitle.clean(" True or false? "))
        assertEquals("False", PageTitle.clean("False"))
    }

    @Test
    fun storedJunkTitles_areDroppedOnLoad() {
        val tabs = TabStore.decode("""{"tabs":[{"id":"a","url":"https://a.example/","title":"false"}]}""")
        assertEquals("", tabs.tabs.single().title)
        val history = HistoryStore.decode("""{"entries":[{"url":"https://a.example/","title":"false"}]}""")
        assertEquals("https://a.example/", history.single().title)
        val closed = ClosedTabStore.decode("""{"entries":[{"url":"https://a.example/","title":"false"}]}""")
        assertEquals("", closed.single().title)
    }
}
