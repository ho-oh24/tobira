package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BarHeightTest {
    @Test
    fun choosableHeightsAreOnTheSlider() {
        for (bar in listOf(BarHeight.TAB_BAR, BarHeight.ADDRESS_BAR)) {
            assertEquals(0, (bar.max - bar.min) % BarHeight.STEP)
            assertEquals(bar.default, bar.onStep(bar.default))
            assertEquals(bar.min, bar.onStep(0))
            assertEquals(bar.max, bar.onStep(999))
            assertEquals(bar.min + 2, bar.onStep(bar.min + 1))
        }
    }

    @Test
    fun theUrlFieldFitsInTheBar() {
        assertEquals("as it always was", 34, BarHeight.urlField(44))
        assertEquals(32, BarHeight.urlField(36))
        assertEquals(62, BarHeight.urlField(72))
        val fields = (36..72).map(BarHeight::urlField)
        assertEquals("never lower in a higher bar", fields.sorted(), fields)
        assertTrue((36..72).all { BarHeight.urlField(it) < it })
    }

    @Test
    fun aBarAtTheSideGetsWider() {
        assertEquals(132, BarHeight.sideWidth(132, 32))
        assertEquals(198, BarHeight.sideWidth(132, 48))
    }
}
