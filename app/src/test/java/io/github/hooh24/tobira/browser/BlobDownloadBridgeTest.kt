package io.github.hooh24.tobira.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlobDownloadBridgeTest {
    @Test
    fun recognizesBlobUrls() {
        assertTrue(BlobDownloadBridge.isBlobUrl("blob:https://example.com/1"))
        assertTrue(BlobDownloadBridge.isBlobUrl("BLOB:null/1"))
        assertFalse(BlobDownloadBridge.isBlobUrl("https://example.com/blob:1"))
        assertFalse(BlobDownloadBridge.isBlobUrl("data:text/plain,blob:"))
    }

    @Test
    fun scriptQuotesItsArguments() {
        val script = BlobDownloadBridge.buildScript("token-1", "blob:x\"); alert(1); (\"")
        assertTrue(script.contains("window.${BlobDownloadBridge.JS_NAME}"))
        assertTrue(script.contains("(\"token-1\", \"blob:x\\\"); alert(1); (\\\"\", "))
    }
}
