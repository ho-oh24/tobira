package io.github.hooh24.tobira.ui

import io.github.hooh24.tobira.ui.BarScrollDetector.Action.HIDE
import io.github.hooh24.tobira.ui.BarScrollDetector.Action.SHOW
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarScrollDetectorTest {
    private val detector = BarScrollDetector(hideDistance = 30f, showDistance = 20f)
    private var y = 500f
    private var scroll = 0
    private var canHide = true

    private fun down(at: Int = scroll) {
        y = 500f
        scroll = at
        detector.onDown(100f, y, scroll)
    }

    /** Moves the finger; the page scrolls along with it unless [pageMoves] is off. */
    private fun drag(dy: Int, pageMoves: Boolean = true): BarScrollDetector.Action? {
        y += dy
        val byFinger = detector.onMove(100f, y)
        val byPage = if (pageMoves) scrollTo((scroll - dy).coerceAtLeast(0)) else null
        return byFinger ?: byPage
    }

    private fun scrollTo(position: Int): BarScrollDetector.Action? {
        scroll = position
        return detector.onScroll(scroll) { canHide }
    }

    private fun hide() {
        down(at = 1000)
        assertEquals(HIDE, drag(-40))
    }

    @Test
    fun scrollingDownFarEnoughHides() {
        down()
        assertNull(drag(-20))
        assertEquals(HIDE, drag(-15))
        assertTrue(detector.hidden)
        assertNull("only once", drag(-100))
    }

    @Test
    fun aFlickHidesByTheFlingAfterIt() {
        down()
        assertNull(drag(-18))
        detector.onUp()
        assertNull(scrollTo(28))
        assertEquals(HIDE, scrollTo(60))
    }

    @Test
    fun jitterDoesNotAddUp() {
        down(at = 1000)
        repeat(20) {
            assertNull(drag(-10))
            assertNull(drag(10))
        }
    }

    @Test
    fun pagesThatScrollByThemselvesDoNotHide() {
        assertNull("never touched", scrollTo(3000))
        down()
        detector.onUp()
        assertNull("a tap on a link to an anchor", scrollTo(5000))
    }

    @Test
    fun aFingerThatDoesNotScrollThePageDoesNotHide() {
        down()
        assertNull(drag(-300, pageMoves = false))
    }

    @Test
    fun shortPagesAndOtherReasonsKeepTheBars() {
        canHide = false
        down()
        assertNull(drag(-200))
        assertFalse(detector.hidden)
        canHide = true
        assertEquals("not forgotten meanwhile", HIDE, drag(-1))
    }

    @Test
    fun turningBackShows() {
        hide()
        assertNull(drag(-50))
        assertNull(drag(15))
        assertEquals(SHOW, drag(10))
        assertNull(drag(-20))
        assertEquals("and hides again", HIDE, drag(-20))
    }

    @Test
    fun aFingerMovingDownShowsEvenIfThePageCannotScroll() {
        hide()
        detector.onUp()
        down()
        assertNull(drag(15, pageMoves = false))
        assertEquals(SHOW, drag(10, pageMoves = false))
    }

    @Test
    fun sidewaysSwipesDoNotShow() {
        hide()
        detector.onUp()
        detector.onDown(100f, 500f, scroll)
        assertNull(detector.onMove(300f, 530f))
    }

    @Test
    fun reachingTheTopShows() {
        hide()
        assertEquals(SHOW, scrollTo(0))
        assertFalse(detector.hidden)
    }

    @Test
    fun scrollingUpWithoutAFingerShows() {
        hide()
        detector.onUp()
        assertNull(scrollTo(1500))
        assertNull(scrollTo(1490))
        assertEquals(SHOW, scrollTo(1470))
    }

    /** Hidden bars make the page area taller, which pushes a page at its end back up. */
    @Test
    fun scrollingBecauseOfTheNewSizeDoesNotCount() {
        hide()
        detector.onUp()
        detector.onScrollAdjusted(900)
        assertNull(detector.onSettled(900))
        assertNull(scrollTo(895))
        assertTrue(detector.hidden)
    }

    @Test
    fun aPageThatBecameTooShortGetsTheBarsBackAndKeepsThemUntilTheNextTouch() {
        hide()
        detector.onScrollAdjusted(0)
        assertEquals(SHOW, detector.onSettled(0))
        scroll = 0
        assertNull(drag(-100))
        detector.onUp()
        down()
        assertEquals(HIDE, drag(-100))
    }

    @Test
    fun settlingWithTheBarsShownDoesNothing() {
        down()
        assertNull(detector.onSettled(0))
    }

    @Test
    fun barsShownForAnotherReasonStayUntilTheNextTouch() {
        hide()
        detector.onShown()
        assertFalse(detector.hidden)
        assertNull("the fling goes on", scrollTo(3000))
        down()
        assertEquals(HIDE, drag(-40))
    }

    @Test
    fun pinchingNeitherHidesNorShows() {
        down()
        detector.onSecondFinger()
        assertNull(drag(-200))
        hide()
        detector.onSecondFinger()
        assertNull(drag(200))
    }

    @Test
    fun onlyPagesWithEnoughLeftToScrollAreLongEnough() {
        fun isLongEnough(room: Int) = BarScrollDetector.isLongEnough(room, barsHeight = 80, minRoom = 100f)
        assertFalse(isLongEnough(0))
        assertFalse(isLongEnough(179))
        assertTrue(isLongEnough(180))
    }

    /** Drags by [dy] with a part of the page scrolling along, the page itself staying at its top. */
    private fun dragPart(position: Int, dy: Int, part: String = "a"): BarScrollDetector.Action? {
        y += dy
        return detector.onMove(100f, y) ?: detector.onScroll(position, part) { canHide }
    }

    @Test
    fun aPartOfThePageHidesAndShowsToo() {
        down()
        assertNull("only says where it is", dragPart(500, -5))
        assertEquals(HIDE, dragPart(540, -40))
        assertNull("the page itself is at its top all the time", detector.onSettled(0))
        assertTrue(detector.hidden)
        detector.onUp()
        down()
        assertNull(dragPart(560, -20))
        assertEquals(SHOW, dragPart(460, 100))
    }

    @Test
    fun aPartScrolledToItsTopShows() {
        down()
        dragPart(500, -5)
        assertEquals(HIDE, dragPart(540, -40))
        detector.onUp()
        assertEquals(SHOW, detector.onScroll(0, "a") { canHide })
    }

    @Test
    fun positionsOfDifferentPartsAreNotCompared() {
        down()
        assertNull(dragPart(0, -20))
        assertNull(dragPart(3000, -20, part = "b"))
        assertFalse(detector.hidden)
        assertEquals(HIDE, dragPart(3040, -40, part = "b"))
    }
}
