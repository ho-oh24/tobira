package io.github.hooh24.tobira.ui

import io.github.hooh24.tobira.ui.FloatingMenuGeometry.Space
import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingMenuGeometryTest {

    private fun space(bar: IntRange?, atTop: Boolean = false) = FloatingMenuGeometry.space(
        height = 2000,
        insetTop = 100,
        insetBottom = 50,
        barTop = bar?.first,
        barBottom = bar?.last,
        atTop = atTop,
        gap = 6,
        margin = 8,
    )

    @Test
    fun endsRightAboveABarAtTheBottom() {
        assertEquals(Space(108, 1794), space(1800..1950))
    }

    @Test
    fun beginsRightBelowABarAtTheTop() {
        assertEquals(Space(256, 1942), space(100..250, atTop = true))
    }

    @Test
    fun staysOffTheEdgesWithoutABar() {
        assertEquals(Space(108, 1942), space(null))
    }

    @Test
    fun hasNoHeightWithoutRoom() {
        assertEquals(0, space(40..90).height)
    }
}
