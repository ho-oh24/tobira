package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabListSelectionTest {

    private fun after(
        old: String,
        new: String,
        selected: String?,
        active: Pair<String?, String?>,
        byPosition: Boolean = true,
    ): String? = TabListSelection.afterChange(
        oldIds = old.map { it.toString() },
        newIds = new.map { it.toString() },
        selectedId = selected,
        oldActiveId = active.first,
        activeId = active.second,
        byPosition = byPosition,
    )

    @Test
    fun opensAtTheActiveTab() {
        assertEquals("b", after("", "abc", selected = null, active = null to "b"))
        assertEquals("b", after("", "abc", selected = null, active = null to "b", byPosition = false))
    }

    @Test
    fun staysWhereTheUserScrolled() {
        assertEquals("c", after("abc", "abc", selected = "c", active = "a" to "a"))
    }

    @Test
    fun staysWhenAnotherTabCloses() {
        assertEquals("c", after("abcd", "bcd", selected = "c", active = "d" to "d"))
        // Also when that was the active one, whose neighbour is active now.
        assertEquals("c", after("abcd", "bcd", selected = "c", active = "a" to "b"))
    }

    @Test
    fun movesToTheLeftNeighbourWhenClosed() {
        assertEquals("b", after("abcd", "abd", selected = "c", active = "a" to "a"))
        assertEquals("b", after("abcd", "bcd", selected = "a", active = "d" to "d"))
        assertEquals("x", after("a", "x", selected = "a", active = "a" to "x"))
    }

    @Test
    fun rowsFollowTheActiveTabWhenClosed() {
        assertEquals("a", after("abcd", "abd", selected = "c", active = "a" to "a", byPosition = false))
    }

    @Test
    fun goesToATabBroughtBack() {
        assertEquals("b", after("acd", "abcd", selected = "d", active = "a" to "b"))
        assertEquals("b", after("acd", "abcd", selected = "a", active = "a" to "b", byPosition = false))
        // Undoing the close of the only tab replaces the blank one.
        assertEquals("a", after("x", "a", selected = "x", active = "x" to "a"))
    }

    @Test
    fun nothingToSelectWithoutTabs() {
        assertNull(after("a", "", selected = "a", active = "a" to null))
    }
}
