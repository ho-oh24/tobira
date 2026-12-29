package io.github.hooh24.tobira.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionSearchTest {
    @Test
    fun decodesAndNormalizesScriptResult() {
        assertEquals("東京 \"駅\"", SelectionSearch.decodeScriptResult("\"  東京\\n \\\"駅\\\" \""))
        assertNull(SelectionSearch.decodeScriptResult("\" \\n \""))
        assertNull(SelectionSearch.decodeScriptResult("null"))
        assertNull(SelectionSearch.decodeScriptResult(null))
    }

    @Test
    fun recognizesOnlyWebViewsWebSearchTitle() {
        assertTrue(SelectionSearch.isWebSearchTitle("ウェブ検索"))
        assertTrue(SelectionSearch.isWebSearchTitle("Web search"))
        assertFalse(SelectionSearch.isWebSearchTitle("検索"))
        assertFalse(SelectionSearch.isWebSearchTitle("共有"))
        assertFalse(SelectionSearch.isWebSearchTitle(null))
    }
}
