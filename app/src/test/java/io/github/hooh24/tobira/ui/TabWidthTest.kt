package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabWidthTest {
    @Test
    fun narrowestIsTheIconAndDefaultHasATitle() {
        assertTrue(TabWidth.isIconOnly(TabWidth.MIN))
        assertFalse(TabWidth.isIconOnly(TabWidth.DEFAULT))
        assertFalse(TabWidth.isIconOnly(TabWidth.MAX))
    }

    /** The slider refuses anything between its steps. */
    @Test
    fun everyWidthGivesAStepOfTheSlider() {
        for (width in 0..400) {
            val step = TabWidth.onStep(width)
            assertTrue("$width", step in TabWidth.MIN..TabWidth.MAX && (step - TabWidth.MIN) % TabWidth.STEP == 0)
        }
        for (width in listOf(TabWidth.MIN, TabWidth.DEFAULT, TabWidth.MAX)) assertEquals(width, TabWidth.onStep(width))
    }
}
