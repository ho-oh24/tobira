package io.github.hooh24.tobira.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabBarRowTest {
    private fun up(dx: Float, dy: Float) = TabBarRow.isSwipeUp(dx, dy, threshold = 16f)

    @Test
    fun onlyAClearSwipeUpCounts() {
        assertTrue(up(0f, -20f))
        assertTrue(up(10f, -20f))
        assertFalse("too short", up(0f, -15f))
        assertFalse("down closes the tab", up(0f, 40f))
        assertFalse("sideways scrolls", up(-30f, -20f))
        assertFalse("too slanted", up(19f, -20f))
    }
}
