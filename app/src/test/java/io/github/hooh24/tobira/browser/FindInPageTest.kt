package io.github.hooh24.tobira.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FindInPageTest {

    @Test
    fun emptyQueryShowsNoCount() {
        assertEquals("", FindInPage.countText("", 0, 0))
        // A late result of the query just deleted.
        assertEquals("", FindInPage.countText("", 2, 5))
    }

    @Test
    fun noMatchIsZeroOfZero() {
        assertEquals("0/0", FindInPage.countText("abc", 0, 0))
        assertEquals("0/0", FindInPage.countText("abc", -1, 0))
    }

    @Test
    fun ordinalIsShownOneBased() {
        assertEquals("1/1", FindInPage.countText("abc", 0, 1))
        assertEquals("3/12", FindInPage.countText("abc", 2, 12))
        assertEquals("12/12", FindInPage.countText("abc", 11, 12))
    }

    @Test
    fun whitespaceIsAQuery() {
        assertEquals("1/4", FindInPage.countText(" ", 0, 4))
        assertTrue(FindInPage.canMove(" ", 4))
    }

    @Test
    fun movingNeedsAQueryAndAMatch() {
        assertTrue(FindInPage.canMove("abc", 1))
        assertFalse(FindInPage.canMove("abc", 0))
        assertFalse(FindInPage.canMove("", 3))
    }
}
