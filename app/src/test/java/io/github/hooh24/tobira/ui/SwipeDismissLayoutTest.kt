package io.github.hooh24.tobira.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeDismissLayoutTest {
    private fun dismiss(offset: Float, velocity: Float) =
        SwipeDismissLayout.shouldDismiss(offset, velocity, width = 1000, flingVelocity = 1500f)

    @Test
    fun slowDragNeedsDistance() {
        assertTrue(dismiss(400f, 0f))
        assertTrue(dismiss(-400f, 0f))
        assertFalse(dismiss(300f, 0f))
        assertFalse(dismiss(0f, 0f))
    }

    @Test
    fun flingDismissesOnlyInDragDirection() {
        assertTrue(dismiss(50f, 2000f))
        assertTrue(dismiss(-50f, -2000f))
        assertFalse(dismiss(50f, -2000f))
        assertFalse("flicked back after a long drag", dismiss(600f, -2000f))
    }
}
