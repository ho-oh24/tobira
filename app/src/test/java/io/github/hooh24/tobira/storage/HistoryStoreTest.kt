package io.github.hooh24.tobira.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryStoreTest {

    private val prefix = "content://io.github.hooh24.tobira.fileprovider/opened_html/"

    @Test
    fun webPagesAreRecorded() {
        assertTrue(HistoryStore.isRecordable("https://example.com/", prefix))
        assertTrue(HistoryStore.isRecordable("http://example.com/", null))
    }

    @Test
    fun openedHtmlFilesAreRecorded() {
        assertTrue(HistoryStore.isRecordable("${prefix}abc/page.html", prefix))
    }

    @Test
    fun otherSchemesAreNot() {
        assertFalse(HistoryStore.isRecordable("${prefix}abc/page.html", null))
        assertFalse(HistoryStore.isRecordable("content://other.provider/opened_html/a.html", prefix))
        assertFalse(HistoryStore.isRecordable("data:text/html,hi", prefix))
        assertFalse(HistoryStore.isRecordable("", prefix))
    }

    @Test
    fun localFileFallsBackToFileName() {
        assertEquals("メモ 1.html", HistoryStore.fallbackTitle("${prefix}abc/%E3%83%A1%E3%83%A2%201.html"))
        assertEquals("https://example.com/", HistoryStore.fallbackTitle("https://example.com/"))
    }
}
