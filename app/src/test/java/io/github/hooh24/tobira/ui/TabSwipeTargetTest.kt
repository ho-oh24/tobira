package io.github.hooh24.tobira.ui

import io.github.hooh24.tobira.ui.TabSwipeTarget.Existing
import io.github.hooh24.tobira.ui.TabSwipeTarget.NewTab
import io.github.hooh24.tobira.ui.TabSwipeTarget.None
import org.junit.Assert.assertEquals
import org.junit.Test

class TabSwipeTargetTest {
    private fun at(index: Int, step: Int, count: Int = 3, lastUnused: Boolean = false) =
        TabSwipeTarget.at(index, step, count, lastUnused)

    @Test
    fun neighboursInTheMiddle() {
        assertEquals(Existing(2), at(1, 1))
        assertEquals(Existing(0), at(1, -1))
        assertEquals(Existing(1), at(1, 0))
    }

    @Test
    fun newTabAfterTheLast() {
        assertEquals(NewTab, at(2, 1))
        assertEquals(NewTab, at(1, 2))
        assertEquals("after it, the first again", Existing(0), at(2, 2))
        assertEquals(NewTab, at(0, 1, count = 1))
    }

    @Test
    fun noNewTabAfterAnUnusedOne() {
        assertEquals(Existing(0), at(2, 1, lastUnused = true))
        assertEquals(None, at(0, 1, count = 1, lastUnused = true))
    }

    @Test
    fun beforeTheFirstComesTheLast() {
        assertEquals(Existing(2), at(0, -1))
        assertEquals(Existing(2), at(0, -1, lastUnused = true))
        assertEquals(None, at(0, -1, count = 1))
    }

    @Test
    fun noTabs() {
        assertEquals(None, at(0, 1, count = 0))
        assertEquals(None, at(-1, 0))
    }

    @Test
    fun goesByWhenTabsWereViewed() {
        val order = TabSwipeTarget.viewedOrder(listOf(30, 10, 40, 20))
        assertEquals(listOf(1, 3, 0, 2), order)
        fun from(index: Int, step: Int, lastUnused: Boolean = false) = TabSwipeTarget.at(order, index, step, lastUnused)
        assertEquals(Existing(3), from(1, 1))
        assertEquals(Existing(3), from(0, -1))
        assertEquals("the oldest, then the newest", Existing(2), from(1, -1))
        assertEquals(NewTab, from(2, 1))
        assertEquals(Existing(1), from(2, 1, lastUnused = true))
        assertEquals(None, TabSwipeTarget.at(emptyList(), 0, 1, false))
    }

    @Test
    fun tabsViewedAtTheSameTimeKeepTheirPlaces() {
        assertEquals(listOf(0, 1, 3, 2), TabSwipeTarget.viewedOrder(listOf(0, 0, 5, 0)))
    }
}
