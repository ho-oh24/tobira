package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PageFrameTest {
    private val whole = PaneBounds(0, 40, 400, 800)

    @Test
    fun thePageIsBetweenTheBarsAndGetsAllWithoutThem() {
        val frame = PageFrame(whole, top = 80, bottom = 50, left = 100)
        assertEquals(PaneBounds(100, 120, 400, 750), frame.betweenBars)
        assertEquals(frame.betweenBars, frame.visible(0f))
        assertEquals(PaneBounds(50, 80, 400, 775), frame.visible(0.5f))
        assertEquals(whole, frame.visible(1f))
    }

    /** Taking on the other size happens at rest, and must not move the start of the page. */
    @Test
    fun theLargePageStartsWhereTheSmallOneDoes() {
        for (frame in listOf(PageFrame(whole, top = 81), PageFrame(whole, left = 133), PageFrame(whole, right = 133, bottom = 77))) {
            assertEquals(frame.betweenBars.left, whole.left + frame.shiftX(0f))
            assertEquals(frame.betweenBars.top, whole.top + frame.shiftY(0f))
            assertEquals(0, frame.shiftX(1f))
            assertEquals(0, frame.shiftY(1f))
        }
    }

    @Test
    fun barsBelowOrToTheRightDoNotMoveThePage() {
        val frame = PageFrame(whole, right = 100, bottom = 50)
        for (hidden in listOf(0f, 0.3f, 1f)) {
            assertEquals(0, frame.shiftX(hidden))
            assertEquals(0, frame.shiftY(hidden))
        }
    }

    @Test
    fun aTinyWindowLeavesNothingRatherThanLess() {
        val page = PageFrame(PaneBounds(0, 0, 50, 60), top = 40, bottom = 40, left = 80).betweenBars
        assertEquals(0, page.width)
        assertEquals(0, page.height)
    }
}
