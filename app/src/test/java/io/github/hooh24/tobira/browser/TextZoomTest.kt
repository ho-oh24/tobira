package io.github.hooh24.tobira.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class TextZoomTest {

    @Test
    fun defaultKeepsTheDeviceSize() {
        for (deviceZoom in listOf(85, 100, 115, 130, 200)) {
            assertEquals(deviceZoom, TextZoom.effective(deviceZoom, TextZoom.DEFAULT))
        }
    }

    @Test
    fun percentIsRelativeToTheDeviceSize() {
        assertEquals(150, TextZoom.effective(100, 150))
        assertEquals(156, TextZoom.effective(130, 120))
        assertEquals(65, TextZoom.effective(130, 50))
    }

    @Test
    fun outOfRangePercentIsLimited() {
        assertEquals(TextZoom.MAX, TextZoom.effective(100, 100_000))
        assertEquals(TextZoom.MIN, TextZoom.effective(100, -5))
    }

    @Test
    fun stepsStopAtTheLimits() {
        assertEquals(110, TextZoom.step(100, +1))
        assertEquals(90, TextZoom.step(100, -1))
        assertEquals(TextZoom.MAX, TextZoom.step(TextZoom.MAX, +1))
        assertEquals(TextZoom.MIN, TextZoom.step(TextZoom.MIN, -1))
    }

    @Test
    fun stepsFromInBetweenGoToTheNextMultiple() {
        assertEquals(110, TextZoom.step(105, +1))
        assertEquals(100, TextZoom.step(105, -1))
    }
}
