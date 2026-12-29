package io.github.hooh24.tobira.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebViewTouchHelperTest {

    private fun delay(lastRootScrollAt: Long, flingReleasedAt: Long, flingScrolledRoot: Boolean) =
        WebViewTouchHelper.restartDelayMs(10_000L, lastRootScrollAt, flingReleasedAt, flingScrolledRoot)

    @Test
    fun touchDuringPageFlingIsRestarted() {
        assertEquals(WebViewTouchHelper.RESTART_DELAY_MS, delay(9_990L, 6_000L, true))
    }

    @Test
    fun touchAfterPageStoppedIsLeftAlone() {
        assertNull(delay(9_000L, 8_000L, true))
    }

    @Test
    fun scriptScrollWithoutFlingIsLeftAlone() {
        assertNull(delay(9_990L, 0L, false))
    }

    @Test
    fun touchSoonAfterInnerFlingWaitsLonger() {
        assertEquals(WebViewTouchHelper.RESTART_DELAY_UNSURE_MS, delay(0L, 9_000L, false))
        assertNull(delay(0L, 7_000L, false))
    }
}
