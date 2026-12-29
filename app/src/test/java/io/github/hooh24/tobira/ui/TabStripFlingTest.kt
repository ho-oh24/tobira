package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class TabStripFlingTest {

    /** A card with its margins is about this wide on a phone. */
    private val card = 316f

    @Test
    fun onlyStrongFlicksReachFar() {
        assertEquals(0f, TabStripFling.reach(1400f), 0f)
        assertTrue(TabStripFling.reach(2000f) > card)
        assertEquals("the whole reach", 1515f, TabStripFling.reach(2500f), 1f)
        assertEquals("the whole reach", 2925f, TabStripFling.reach(4000f), 1f)
        assertEquals(-TabStripFling.reach(2000f), TabStripFling.reach(-2000f), 0.01f)
        assertEquals(0f, TabStripFling.reach(0f), 0f)
    }

    /** How many cards a flick from rest passes, let go after dragging by [dragged] dp. */
    private fun cardsPassed(velocity: Float, dragged: Int, pitch: Int = card.toInt()): Int {
        val start = 50 * pitch
        val offset = if (velocity < 0f) start - dragged else start + dragged
        val reach = TabStripFling.reach(velocity).roundToInt()
        return TabStripSnap.landing(offset, velocity, reach, from = start, cardPitch = pitch, count = 101) - 50
    }

    @Test
    fun lightFlicksPassExactlyOneCard() {
        for (pitch in listOf(168, 278, 316)) {
            for (speed in 150..1400 step 50) {
                for (dragged in listOf(0, 20, 60, 100, 150)) {
                    assertEquals("$speed $dragged $pitch", 1, cardsPassed(speed.toFloat(), dragged, pitch))
                    assertEquals("-$speed $dragged $pitch", -1, cardsPassed(-speed.toFloat(), dragged, pitch))
                }
            }
        }
    }

    @Test
    fun fasterFlicksPassMoreCards() {
        val expected = mapOf(1600f to 1, 1800f to 1, 2000f to 2, 2250f to 4, 2500f to 5, 3000f to 6, 4000f to 9, 6000f to 17)
        for ((speed, cards) in expected) {
            assertEquals("$speed", cards, cardsPassed(speed, dragged = 60))
            assertEquals("-$speed", -cards, cardsPassed(-speed, dragged = 60))
        }
        val passed = (150..6000 step 10).map { cardsPassed(it.toFloat(), dragged = 60) }
        assertTrue(passed.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun alwaysArrivesWithoutEverTurningBack() {
        for (velocity in listOf(0f, 60f, 200f, 399f, 401f, 700f, 2000f, 9000f)) {
            for (distance in listOf(1f, 60f, 119f, 121f, card, 2 * card, 7 * card)) {
                val fling = TabStripFling(velocity, distance)
                val steps = (0..200).map { fling.progress(it / 200f) }
                assertEquals(0f, steps.first(), 0.0001f)
                assertEquals(1f, steps.last(), 0f)
                assertEquals("no jump at the end", 1f, fling.progress(0.9999f), 0.01f)
                assertTrue("$velocity $distance", steps.zipWithNext().all { (a, b) -> b >= a - 0.0001f })
                assertTrue(fling.durationMs > 0)
            }
        }
    }

    @Test
    fun startsAtTheFingersSpeed() {
        for (velocity in listOf(300f, 1000f, 3000f)) {
            assertEquals(velocity, TabStripFling(velocity, 3 * card).speedAt(0), 1f)
            assertEquals(velocity, TabStripFling(-velocity, -3 * card).speedAt(0), 1f)
        }
        assertEquals("the other way", 0f, TabStripFling(300f, -50f).speedAt(0), 0f)
    }

    @Test
    fun speedMatchesTheWayCovered() {
        val distance = 6 * card
        val fling = TabStripFling(2000f, distance)
        for (ms in 25L until fling.durationMs - 20L step 25L) {
            val before = fling.progress((ms - 5f) / fling.durationMs)
            val after = fling.progress((ms + 5f) / fling.durationMs)
            assertEquals((after - before) * distance / 0.01f, fling.speedAt(ms), 40f)
        }
        assertEquals(0f, fling.speedAt(fling.durationMs + 1L), 0f)
    }

    /** Slowing down and then speeding up again is what felt jerky. */
    @Test
    fun theSpeedNeverRisesAgainOnceItFell() {
        for (velocity in listOf(0f, 200f, 450f, 700f, 1000f, 2000f, 5000f)) {
            for (distance in listOf(60f, card, 2 * card, 6 * card, 12 * card)) {
                val fling = TabStripFling(velocity, distance)
                val speeds = (0L..fling.durationMs step 5L).map { fling.speedAt(it) }
                val peak = speeds.indexOf(speeds.max())
                assertTrue("$velocity $distance", speeds.drop(peak).zipWithNext().all { (a, b) -> b <= a + 0.01f })
                assertTrue("$velocity $distance", speeds.take(peak).zipWithNext().all { (a, b) -> b >= a - 0.01f })
            }
        }
    }

    @Test
    fun doesNotCrawlTowardsTheEnd() {
        val fling = TabStripFling(2000f, 6 * card)
        val slow = (0L until fling.durationMs step 5L).count { fling.speedAt(it) < TabStripTuning.STILL_SPEED_DP }
        assertTrue("$slow", slow * 5 < 80)
    }

    /** The move a flick from rest makes, let go after dragging by 60 dp. */
    private fun flick(velocity: Float) = TabStripFling(velocity, cardsPassed(velocity, dragged = 60) * card - 60f)

    /**
     * One version glided on for too long, the next one stopped too soon; what was asked for is the
     * middle of the two, both in the cards passed and in the time it takes.
     */
    @Test
    fun liesBetweenTheTwoVersionsTriedBefore() {
        class Tried(val cards: Int, val ms: Int)
        val tried = mapOf(
            2250f to (Tried(2, 324) to Tried(6, 1393)),
            2500f to (Tried(3, 387) to Tried(9, 2009)),
            3000f to (Tried(3, 387) to Tried(12, 2200)),
            4000f to (Tried(5, 514) to Tried(18, 2200)),
            5000f to (Tried(6, 577) to Tried(25, 2200)),
            6000f to (Tried(8, 600) to Tried(33, 2200)),
        )
        for ((speed, versions) in tried) {
            val (short, long) = versions
            val cards = cardsPassed(speed, dragged = 60)
            val ms = flick(speed).durationMs
            // Clearly more than the short one, clearly less than the long one.
            assertTrue("$speed: $cards cards", cards >= short.cards * 1.5f && cards <= long.cards * 0.7f)
            assertTrue("$speed: $ms ms", ms >= short.ms * 1.5f && ms <= long.ms * 0.7f)
        }
    }

    @Test
    fun movesAreQuick() {
        assertTrue(TabStripFling(0f, card / 2).durationMs <= 260)
        assertTrue(TabStripFling(200f, card).durationMs <= 300)
        for ((speed, ms) in mapOf(1000f to 281, 2000f to 376, 2500f to 661, 4000f to 1040, 6000f to 1100)) {
            assertEquals("$speed", ms.toFloat(), flick(speed).durationMs.toFloat(), 2f)
        }
    }

    /** Up to 840 ms at a middling speed felt sluggish. */
    @Test
    fun dartsOffAndStopsWithoutLingeringAtAMiddlingSpeed() {
        for (speed in 150..6000 step 50) {
            val fling = flick(speed.toFloat())
            val speeds = (0L until fling.durationMs).map { fling.speedAt(it) }
            val middling = speeds.count { it > TabStripTuning.STILL_SPEED_DP && it < 1200f }
            assertTrue("$speed: $middling ms", middling <= 220)
            val peak = speeds.indexOf(speeds.max())
            assertTrue("$speed: fastest after $peak ms", peak <= 240)
            // The cards must not race off much faster than a finger that was already quick.
            if (speed >= 2000) assertTrue("$speed: ${speeds.max()}", speeds.max() <= speed * 1.67f)
            assertTrue("$speed: nearly there", fling.progress(2f / 3f) >= 0.85f)
        }
    }

    @Test
    fun flickingOnAddsToTheSpeed() {
        assertEquals(2500f, TabStripFling.carryOn(1000f, carried = 1500f, heldMs = 100), 0f)
        assertEquals(-2500f, TabStripFling.carryOn(-1000f, carried = -1500f, heldMs = 100), 0f)
        assertEquals("the other way", -1000f, TabStripFling.carryOn(-1000f, carried = 1500f, heldMs = 100), 0f)
        assertEquals("held still first", 1000f, TabStripFling.carryOn(1000f, carried = 1500f, heldMs = 600), 0f)
        assertTrue(TabStripFling.carriesOn(1000f, carried = 1500f, heldMs = 300))
        assertFalse(TabStripFling.carriesOn(1000f, carried = 1500f, heldMs = 301))
        assertFalse("from rest", TabStripFling.carriesOn(1000f, carried = 0f, heldMs = 100))
        assertEquals("limited", 6000f, TabStripFling.carryOn(5000f, carried = 5000f, heldMs = 100), 0f)
    }
}
