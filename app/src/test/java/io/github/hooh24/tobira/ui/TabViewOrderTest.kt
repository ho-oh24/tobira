package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabViewOrderTest {
    private val viewedAt = linkedMapOf("a" to 1L, "b" to 2L, "c" to 3L)
    private var now = 100L
    private val order = TabViewOrder(
        now = { now },
        latest = { viewedAt.values.max() },
        setViewedAt = { id, time -> if (id in viewedAt) viewedAt[id] = time },
    )

    private fun ids() = viewedAt.entries.sortedBy { it.value }.map { it.key }

    @Test
    fun aChosenTabBecomesTheLatest() {
        order.onChosen("a")
        assertEquals(listOf("b", "c", "a"), ids())
        // In the same millisecond, and with the clock set back.
        order.onChosen("b")
        now = 5
        order.onChosen("c")
        assertEquals(listOf("a", "b", "c"), ids())
    }

    @Test
    fun theOrderStaysWhileSwipingThroughTabs() {
        order.onSwipedTo("b")
        order.onSwipedTo("a")
        assertEquals(listOf("a", "b", "c"), ids())
        assertTrue("only the one it ended at", order.onUsed())
        assertEquals(listOf("b", "c", "a"), ids())
        assertFalse(order.onUsed())
    }

    @Test
    fun choosingAnotherTabCountsTheOneSwipedToFirst() {
        order.onSwipedTo("a")
        order.onChosen("b")
        assertEquals(listOf("c", "a", "b"), ids())
    }

    @Test
    fun aClosedTabIsLeftOut() {
        order.onSwipedTo("gone")
        order.onChosen("a")
        assertEquals(listOf("b", "c", "a"), ids())
    }
}
