package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressBarLayoutTest {
    private fun isDrag(dx: Float, dy: Float) = AddressBarLayout.isHorizontalDrag(dx, dy, touchSlop = 20)

    @Test
    fun tapsAndVerticalMovesAreNotDrags() {
        assertFalse(isDrag(0f, 0f))
        assertFalse("within the slop", isDrag(20f, 0f))
        assertFalse(isDrag(30f, 100f))
        assertFalse("diagonal", isDrag(100f, 100f))
    }

    @Test
    fun sidewaysMovesAreDragsBothWays() {
        assertTrue(isDrag(21f, 0f))
        assertTrue(isDrag(-21f, 0f))
        assertTrue(isDrag(-100f, 50f))
    }

    private fun direction(dx: Float, velocityX: Float = 0f) =
        AddressBarLayout.swipeDirection(dx, velocityX, thresholdPx = 100f, flingVelocityPx = 1000f)

    @Test
    fun swipingLeftGoesToTheNextTab() {
        assertEquals(1, direction(-120f))
        assertEquals(-1, direction(120f))
        assertEquals(0, direction(-99f))
        assertEquals(0, direction(99f))
        assertEquals("slow, but far enough", 1, direction(-120f, velocityX = 500f))
    }

    @Test
    fun flickSwitchesWithoutReachingTheThreshold() {
        assertEquals(1, direction(-30f, velocityX = -1500f))
        assertEquals(-1, direction(30f, velocityX = 1500f))
        assertEquals(0, direction(-30f, velocityX = -900f))
    }

    @Test
    fun flickingBackStays() {
        assertEquals(0, direction(-120f, velocityX = 1500f))
        assertEquals(0, direction(120f, velocityX = -1500f))
        assertEquals(0, direction(0f, velocityX = 1500f))
    }

    private fun steps(offset: Float) = AddressBarLayout.visibleSteps(offset, width = 1000f, span = 1010f)

    @Test
    fun onlyTheCurrentBarShowsAtRestAndWithinTheGap() {
        assertEquals(0..0, steps(0f))
        assertEquals(0..0, steps(10f))
        assertEquals(0..0, steps(-10f))
    }

    @Test
    fun theNextOrPreviousBarFillsTheOpenSide() {
        assertEquals(0..1, steps(-11f))
        assertEquals(-1..0, steps(11f))
        assertEquals(0..1, steps(-999f))
        assertEquals("the current one is gone", 1..1, steps(-1005f))
    }

    @Test
    fun barsFartherAwayShowWhenSwipesPileUp() {
        assertEquals(-2..-1, steps(1500f))
        assertEquals(1..2, steps(-1500f))
    }

    @Test
    fun onlyTabGivesALittle() {
        assertEquals(100f, AddressBarLayout.dragOffset(100f, canSwitchTab = true), 0f)
        assertEquals(20f, AddressBarLayout.dragOffset(100f, canSwitchTab = false), 0.01f)
        assertEquals(-20f, AddressBarLayout.dragOffset(-100f, canSwitchTab = false), 0.01f)
    }
}
