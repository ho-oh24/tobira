package io.github.hooh24.tobira.browser

import io.github.hooh24.tobira.browser.BlobDownloadTokens.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlobDownloadTokensTest {
    private var now = 1_000L
    private val tokens = BlobDownloadTokens(ttlMillis = 100L, nowMillis = { now })
    private val request = BlobDownloadRequest("blob:https://example.com/1", null, "text/csv")

    @Test
    fun acceptsATokenOnlyOnce() {
        val token = tokens.issue(request)
        assertEquals(Result.Accepted(request), tokens.consume(token, request.blobUrl))
        assertEquals(Result.Unknown, tokens.consume(token, request.blobUrl))
    }

    @Test
    fun ignoresTokensThatWereNeverIssued() {
        val token = tokens.issue(request)
        assertEquals(Result.Unknown, tokens.consume("forged", request.blobUrl))
        assertEquals(Result.Unknown, tokens.consume(null, request.blobUrl))
        // The guess does not use up the real one.
        assertEquals(Result.Accepted(request), tokens.consume(token, request.blobUrl))
    }

    @Test
    fun rejectsAnotherUrlAndUsesUpTheToken() {
        val token = tokens.issue(request)
        assertEquals(Result.Rejected, tokens.consume(token, "blob:https://example.com/2"))
        assertEquals(Result.Unknown, tokens.consume(token, request.blobUrl))
        assertEquals(Result.Rejected, tokens.consume(tokens.issue(request), null))
    }

    @Test
    fun rejectsExpiredTokens() {
        val fresh = tokens.issue(request)
        now += 99
        assertEquals(Result.Accepted(request), tokens.consume(fresh, request.blobUrl))
        val stale = tokens.issue(request)
        now += 100
        assertEquals(Result.Rejected, tokens.consume(stale, request.blobUrl))
    }

    @Test
    fun discardReportsWhetherTheTokenWasStillUnused() {
        val token = tokens.issue(request)
        assertTrue(tokens.discard(token))
        assertFalse(tokens.discard(token))
        assertFalse(tokens.discard(null))
        assertEquals(Result.Unknown, tokens.consume(token, request.blobUrl))
    }

    @Test
    fun discardAllWithdrawsEverything() {
        assertFalse(tokens.discardAll())
        val token = tokens.issue(request)
        assertTrue(tokens.discardAll())
        assertEquals(Result.Unknown, tokens.consume(token, request.blobUrl))
    }

    @Test
    fun givesEachDownloadItsOwnToken() {
        assertNotEquals(tokens.issue(request), tokens.issue(request))
    }
}
