package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EngineWheelTest {
    /** Where the list is after the finger moved by each of [deltas] in turn. */
    private fun drag(vararg deltas: Float, count: Int = 5): Float =
        deltas.fold(0f) { position, delta -> EngineWheel.drag(position, delta, rowHeight = 100f, count = count) }

    private fun step(vararg deltas: Float, count: Int = 5) = EngineWheel.step(drag(*deltas, count = count))

    @Test
    fun hardlyMovedStaysOnTheEngineInUse() {
        assertEquals(0, step(0f))
        assertEquals(0, step(-49f))
        assertEquals(0, step(49f))
    }

    @Test
    fun movesOneEngineForEachRowTheFingerGoesEitherWay() {
        assertEquals(1, step(-51f))
        assertEquals(1, step(-149f))
        assertEquals(3, step(-300f))
        assertEquals(-1, step(51f))
        assertEquals(-3, step(300f))
    }

    @Test
    fun manySmallMovesGoAsFarAsOneLargeOne() {
        assertEquals(3f, drag(*FloatArray(30) { -10f }), 0.001f)
        assertEquals(-3f, drag(*FloatArray(30) { 10f }), 0.001f)
    }

    @Test
    fun swipingFarUpStopsAfterOneLap() {
        assertEquals(5, step(-2000f))
        assertEquals(5, step(*FloatArray(200) { -10f }))
        assertEquals(3, step(-2000f, count = 3))
    }

    @Test
    fun swipingFarDownStopsAsFarAsSwipingUpDoes() {
        assertEquals(-5, step(2000f))
        assertEquals(-3, step(2000f, count = 3))
    }

    @Test
    fun turningBackAfterTheStopMovesAtOnce() {
        assertEquals(4, step(-2000f, 100f))
        assertEquals(-4, step(2000f, -100f))
    }

    /** The places from -4 to 4 that are drawn solid. */
    private fun solid(step: Int, index: Int, count: Int) =
        (-4..4).filter { EngineWheel.inCurrentLap(it, step, index, count) }

    @Test
    fun onlyTheLapInUseIsSolid() {
        assertEquals(listOf(0, 1, 2), solid(step = 0, index = 0, count = 3))
        assertEquals(listOf(-1, 0, 1), solid(step = 0, index = 1, count = 3))
        assertEquals(listOf(-2, -1, 0), solid(step = 0, index = 2, count = 3))
    }

    @Test
    fun theSolidLapChangesPastEitherEndOfTheList() {
        assertEquals(listOf(-1, 0, 1), solid(step = 1, index = 1, count = 3))
        assertEquals(listOf(2, 3, 4), solid(step = 2, index = 1, count = 3))
        assertEquals(listOf(-4, -3, -2), solid(step = -2, index = 1, count = 3))
    }

    @Test
    fun onlyTheIconInTheMiddleIsLarge() {
        assertEquals(1.5f, EngineWheel.scale(place = 2, position = 2f), 0f)
        assertEquals(1.25f, EngineWheel.scale(place = 2, position = 1.5f), 0.001f)
        assertEquals(1f, EngineWheel.scale(place = 3, position = 2f), 0f)
        assertEquals(1f, EngineWheel.scale(place = -4, position = 2f), 0f)
    }

    @Test
    fun aColumnAtTheTopOpensOnTheScreen() {
        fun center(anchorY: Float, bottom: Float = 2000f) =
            EngineWheel.centerBelow(anchorY, halfHeight = 150f, top = 40f, bottom = bottom)
        assertEquals("its top is at the limit", 190f, center(60f), 0f)
        assertEquals("has room where it is", 800f, center(800f), 0f)
        assertEquals("too little height for all of it", 170f, center(60f, bottom = 320f), 0f)
        assertEquals("never above the icon", 60f, center(60f, bottom = 200f), 0f)
    }

    @Test
    fun showsTheWholeLapUpToALimit() {
        assertEquals(listOf(0, 1, 2, 3, 3, 3), (1..6).map(EngineWheel::sideRows))
    }
}
