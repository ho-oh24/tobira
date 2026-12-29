package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TabStripSnapTest {

    @Test
    fun picksTheCardClosestToTheMiddle() {
        assertEquals(0, TabStripSnap.nearest(0, cardPitch = 300, count = 5))
        assertEquals(0, TabStripSnap.nearest(149, cardPitch = 300, count = 5))
        assertEquals(1, TabStripSnap.nearest(151, cardPitch = 300, count = 5))
        assertEquals(3, TabStripSnap.nearest(1000, cardPitch = 300, count = 5))
    }

    @Test
    fun staysWithinTheRow() {
        assertEquals(0, TabStripSnap.nearest(-5000, cardPitch = 300, count = 5))
        assertEquals(4, TabStripSnap.nearest(50000, cardPitch = 300, count = 5))
        assertEquals(0, TabStripSnap.nearest(700, cardPitch = 300, count = 1))
        assertEquals(0, TabStripSnap.nearest(700, cardPitch = 300, count = 0))
        assertEquals(0, TabStripSnap.nearest(700, cardPitch = 0, count = 5))
    }

    private fun landing(offset: Int, velocity: Float, reach: Int = 0, from: Int = offset, headedFor: Int? = null) =
        TabStripSnap.landing(offset, velocity, reach, from, cardPitch = 300, count = 5, headedFor = headedFor)

    @Test
    fun slowReleaseGoesToTheClosestCard() {
        assertEquals(1, landing(offset = 400, velocity = 0f))
        assertEquals(2, landing(offset = 500, velocity = 0f))
        assertEquals(1, landing(offset = 320, velocity = 100f))
    }

    @Test
    fun weakFlickMovesOnToTheNextCardOnItsWay() {
        assertEquals(2, landing(offset = 320, velocity = 200f, reach = 60))
        assertEquals(0, landing(offset = 280, velocity = -200f, reach = -60))
        assertEquals("not back past the middle", 2, landing(offset = 590, velocity = 200f, from = 300))
        assertEquals("from a card at rest", 2, landing(offset = 300, velocity = 200f))
        assertEquals("from a card at rest", 0, landing(offset = 300, velocity = -200f))
    }

    @Test
    fun shortDragMovesOnToTheNextCard() {
        assertEquals("too short", 1, landing(offset = 340, velocity = 0f, from = 300))
        assertEquals(2, landing(offset = 345, velocity = 0f, from = 300))
        assertEquals(0, landing(offset = 255, velocity = 0f, from = 300))
        assertEquals(2, landing(offset = 345, velocity = 100f, from = 300))
        assertEquals("on the way back", 1, landing(offset = 400, velocity = -100f, from = 300))
        assertEquals("at the end", 4, landing(offset = 1250, velocity = 0f, from = 1200))
        assertEquals("at the start", 0, landing(offset = -50, velocity = 0f, from = 0))
    }

    @Test
    fun longDragGoesToTheClosestCard() {
        assertEquals(2, landing(offset = 660, velocity = 0f, from = 300))
        assertEquals(3, landing(offset = 760, velocity = 0f, from = 300))
    }

    @Test
    fun flickBackAfterADragReturns() {
        assertEquals(1, landing(offset = 400, velocity = -800f, from = 300))
        assertEquals(1, landing(offset = 200, velocity = 800f, from = 300))
    }

    /** The end of a glide looks still, so the card about to arrive is the one to leave. */
    @Test
    fun leavesACardThatHadAllButArrived() {
        assertEquals(2, landing(offset = 295, velocity = 800f, from = 280))
        assertEquals(0, landing(offset = 305, velocity = -800f, from = 320))
        assertEquals("still far off", 1, landing(offset = 200, velocity = 800f, from = 150))
        assertEquals("nudged towards it", 1, landing(offset = 360, velocity = 0f, from = 420))
    }

    @Test
    fun flickingOnGoesPastTheCardHeadedFor() {
        assertEquals(2, landing(offset = 150, velocity = 1000f, from = 100, headedFor = 1))
        assertEquals(1, landing(offset = 750, velocity = -1000f, from = 800, headedFor = 2))
        assertEquals("at the end", 4, landing(offset = 1100, velocity = 1000f, from = 1050, headedFor = 4))
    }

    @Test
    fun strongFlickPassesCardsUpToTheEnds() {
        assertEquals(3, landing(offset = 20, velocity = 1000f, reach = 900))
        assertEquals(4, landing(offset = 1200, velocity = 1000f, reach = 900))
        assertEquals(0, landing(offset = 0, velocity = -1000f, reach = -900))
        assertEquals(0, TabStripSnap.landing(0, 1000f, 900, from = 0, cardPitch = 300, count = 0))
    }
}
