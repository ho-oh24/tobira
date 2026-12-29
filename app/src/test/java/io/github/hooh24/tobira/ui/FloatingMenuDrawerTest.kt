package io.github.hooh24.tobira.ui

import io.github.hooh24.tobira.ui.FloatingMenuDrawer.Rest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingMenuDrawerTest {

    private fun drawer(atTop: Boolean = false, compact: Float = 150f, full: Float = 400f) =
        FloatingMenuDrawer().apply {
            this.atTop = atTop
            resize(compact, full)
        }

    private fun FloatingMenuDrawer.assertAt(height: Float, offset: Float = 0f, pulled: Float = 0f) =
        assertEquals(listOf(height, offset, pulled), listOf(this.height, this.offset, this.pulled))

    @Test
    fun opensCompactAndNoLargerThanItsContents() {
        drawer().assertAt(150f)
        assertTrue(drawer().isResting)
        drawer(full = 100f).assertAt(100f)
    }

    @Test
    fun growsBeforeTheTilesScroll() {
        val drawer = drawer()
        assertEquals(200f, drawer.drawOut(200f), 0f)
        drawer.assertAt(350f)
        // The rest is for the tiles.
        assertEquals(50f, drawer.drawOut(200f), 0f)
        drawer.assertAt(400f)
        assertEquals(0f, drawer.drawOut(10f), 0f)
    }

    @Test
    fun shrinksBeforeItIsPulledAwayAndComesBackTheSameWay() {
        val drawer = drawer()
        drawer.drawOut(250f)
        drawer.pushIn(270f)
        drawer.assertAt(150f, pulled = 20f)
        assertEquals(30f, drawer.drawOut(30f), 0f)
        drawer.assertAt(160f)
    }

    @Test
    fun belowABarAtTheTopTheHiddenTilesComeFirst() {
        val drawer = drawer(atTop = true)
        assertEquals(250f, drawer.hidden, 0f)
        drawer.pushIn(100f)
        drawer.assertAt(150f, offset = 100f)
        drawer.pushIn(170f)
        drawer.assertAt(150f, offset = 250f, pulled = 20f)
        // The last ones stay at the lower edge as it goes down.
        drawer.drawOut(120f)
        drawer.assertAt(250f, offset = 150f)
        drawer.drawOut(150f)
        drawer.assertAt(400f)
        // And they go up with it.
        drawer.pushIn(50f)
        drawer.assertAt(350f, offset = 50f)
    }

    @Test
    fun aboveABarAtTheBottomNoTilesAreHiddenFromScrolling() {
        assertEquals(0f, drawer().scrollHidden(100f), 0f)
    }

    @Test
    fun tilesAtTheirEndStayThereWhenTheCardSettles() {
        val drawer = drawer(atTop = true)
        assertEquals(0f, drawer.offsetAt(expanded = false), 0f)
        drawer.drawOut(250f)
        drawer.pushIn(100f)
        assertEquals(250f, drawer.offsetAt(expanded = false), 0f)
        assertEquals(0f, drawer.offsetAt(expanded = true), 0f)
    }

    @Test
    fun keepsItsPlaceWhenTheRoomChanges() {
        val drawer = drawer()
        drawer.resize(120f, 300f)
        drawer.assertAt(120f)
        drawer.expanded = true
        drawer.height = 300f
        drawer.resize(150f, 500f)
        drawer.assertAt(500f)
        drawer.height = 400f
        drawer.resize(150f, 350f)
        drawer.assertAt(350f)
    }

    private fun FloatingMenuDrawer.release(start: Float, velocity: Float = 0f, scrolled: Boolean = false) =
        release(start, scrolled, velocity, threshold = 44f, fling = 300f)

    @Test
    fun closesWhenPulledFarOrFlicked() {
        val drawer = drawer()
        drawer.pushIn(43f)
        assertEquals(Rest.COMPACT, drawer.release(150f))
        assertEquals(Rest.CLOSED, drawer.release(150f, velocity = 300f))
        drawer.pushIn(1f)
        assertEquals(Rest.CLOSED, drawer.release(150f))
        assertEquals(Rest.COMPACT, drawer.release(150f, velocity = -300f))
    }

    @Test
    fun opensUpWhenDrawnOutFarOrFlicked() {
        val drawer = drawer()
        drawer.drawOut(43f)
        assertEquals(Rest.COMPACT, drawer.release(150f))
        assertEquals(Rest.EXPANDED, drawer.release(150f, velocity = -300f))
        // It was going to be larger, not away.
        assertEquals(Rest.COMPACT, drawer.release(150f, velocity = 300f))
        drawer.drawOut(1f)
        assertEquals(Rest.EXPANDED, drawer.release(150f))
    }

    @Test
    fun halfOfAShortWayIsFarEnough() {
        val drawer = drawer(full = 170f)
        drawer.drawOut(9f)
        assertEquals(Rest.COMPACT, drawer.release(150f))
        drawer.drawOut(1f)
        assertEquals(Rest.EXPANDED, drawer.release(150f))
    }

    @Test
    fun goesBackOrClosesFromItsFullHeight() {
        val drawer = drawer()
        drawer.drawOut(250f)
        drawer.pushIn(43f)
        assertEquals(Rest.EXPANDED, drawer.release(400f))
        assertEquals(Rest.CLOSED, drawer.release(400f, velocity = 300f))
        assertEquals(Rest.COMPACT, drawer.release(400f, velocity = 300f, scrolled = true))
        drawer.pushIn(1f)
        assertEquals(Rest.COMPACT, drawer.release(400f))
        assertFalse(drawer.isResting)
    }
}
