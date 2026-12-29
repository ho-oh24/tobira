package io.github.hooh24.tobira.ui

import android.content.res.Configuration
import androidx.recyclerview.widget.ItemTouchHelper
import io.github.hooh24.tobira.ui.TabBarPosition.BOTTOM
import io.github.hooh24.tobira.ui.TabBarPosition.HIDDEN
import io.github.hooh24.tobira.ui.TabBarPosition.LEFT
import io.github.hooh24.tobira.ui.TabBarPosition.RIGHT
import io.github.hooh24.tobira.ui.TabBarPosition.TOP
import org.junit.Assert.assertEquals
import org.junit.Test

class TabBarPositionTest {

    private fun positionsWhere(check: (TabBarPosition) -> Boolean) = TabBarPosition.entries.filter(check).toSet()

    @Test
    fun eachOrientationHasItsOwn() {
        fun at(orientation: Int) = TabBarPosition.forOrientation(orientation, portrait = TOP, landscape = LEFT)
        assertEquals(TOP, at(Configuration.ORIENTATION_PORTRAIT))
        assertEquals(LEFT, at(Configuration.ORIENTATION_LANDSCAPE))
        assertEquals(TOP, at(Configuration.ORIENTATION_UNDEFINED))
    }

    @Test
    fun storedIdsStayTheSame() {
        assertEquals(listOf("bottom", "top", "left", "right", "hidden"), TabBarPosition.entries.map { it.id })
        for (position in TabBarPosition.entries) assertEquals(position, TabBarPosition.fromId(position.id))
        assertEquals(BOTTOM, TabBarPosition.fromId(null))
        assertEquals(BOTTOM, TabBarPosition.fromId("from_the_future"))
    }

    @Test
    fun onlySwipesFromARowToThePageOpenTheList() {
        fun opens(dx: Float, dy: Float) = positionsWhere { it.isSwipeToPage(dx, dy, threshold = 16f) }
        assertEquals(setOf(BOTTOM), opens(0f, -20f))
        assertEquals(setOf(TOP), opens(0f, 20f))
        assertEquals("sideways is the back gesture", emptySet<TabBarPosition>(), opens(60f, 0f))
        assertEquals(emptySet<TabBarPosition>(), opens(-60f, 0f))
        assertEquals("too short", emptySet<TabBarPosition>(), opens(0f, 15f))
        assertEquals("too slanted", emptySet<TabBarPosition>(), opens(19f, 20f))
    }

    @Test
    fun swipingATabOffTheScreenClosesItInRowsOnly() {
        assertEquals(ItemTouchHelper.DOWN, BOTTOM.closeDirection)
        assertEquals(ItemTouchHelper.UP, TOP.closeDirection)
        assertEquals(0, LEFT.closeDirection)
        assertEquals(0, RIGHT.closeDirection)
    }

    @Test
    fun heldTabsMoveAlongTheBar() {
        val sideways = ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        val upright = ItemTouchHelper.UP or ItemTouchHelper.DOWN
        assertEquals(listOf(sideways, sideways, upright, upright), listOf(BOTTOM, TOP, LEFT, RIGHT).map { it.moveDirections })
    }

    @Test
    fun heldTabsLeaveTheBarOnThePagesSideOnly() {
        fun leaves(x: Float, y: Float) = positionsWhere { it.isOverPage(x, y, width = 100, height = 50, margin = 10f) }
        assertEquals(emptySet<TabBarPosition>(), leaves(50f, 25f))
        assertEquals("within the margin", emptySet<TabBarPosition>(), leaves(109f, 59f))
        assertEquals("within the margin", emptySet<TabBarPosition>(), leaves(-9f, -9f))
        assertEquals(setOf(BOTTOM), leaves(50f, -11f))
        assertEquals(setOf(TOP), leaves(50f, 61f))
        assertEquals(setOf(LEFT), leaves(111f, 25f))
        assertEquals(setOf(RIGHT), leaves(-11f, 25f))
    }
}
