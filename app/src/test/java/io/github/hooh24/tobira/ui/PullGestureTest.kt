package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PullGestureTest {
    private val pull = PullGesture(slop = 10f, threshold = 100f)

    private fun start(dx: Float = 0f, dy: Float = 20f) {
        pull.onDown(50f, 50f)
        pull.onMove(50f + dx, 50f + dy)
        pull.onOverscrolledTop()
    }

    @Test
    fun reloadsWhenPulledFarEnough() {
        start()
        assertEquals(0.5f, pull.onMove(50f, 120f)!!, 0.001f)
        assertEquals(1f, pull.onMove(50f, 170f)!!, 0.001f)
        assertTrue(pull.onUp())
        assertFalse(pull.isPulling)
    }

    @Test
    fun lettingGoEarlierOrGoingBackDoesNot() {
        start()
        pull.onMove(50f, 169f)
        assertFalse(pull.onUp())
        start()
        pull.onMove(50f, 200f)
        assertEquals(0f, pull.onMove(50f, 40f)!!, 0f)
        assertFalse(pull.onUp())
    }

    @Test
    fun needsWebViewToSayThatThePageDidNotScroll() {
        pull.onDown(50f, 50f)
        assertNull(pull.onMove(50f, 300f))
        assertFalse(pull.onUp())
    }

    @Test
    fun sidewaysAndTinyMovementsAreNoPull() {
        start(dx = 20f)
        assertFalse(pull.isPulling)
        start(dy = 5f)
        assertFalse(pull.isPulling)
    }

    @Test
    fun aSecondFingerEndsItForTheWholeTouch() {
        start()
        pull.cancel()
        pull.onOverscrolledTop()
        assertNull(pull.onMove(50f, 300f))
        assertFalse(pull.onUp())
    }
}
