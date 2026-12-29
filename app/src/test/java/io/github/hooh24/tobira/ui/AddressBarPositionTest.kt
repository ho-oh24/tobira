package io.github.hooh24.tobira.ui

import io.github.hooh24.tobira.ui.AddressBarPosition.BOTTOM
import io.github.hooh24.tobira.ui.AddressBarPosition.TOP
import org.junit.Assert.assertEquals
import org.junit.Test

class AddressBarPositionTest {

    @Test
    fun storedIdsStayTheSame() {
        assertEquals(listOf("bottom", "top"), AddressBarPosition.entries.map { it.id })
        for (position in AddressBarPosition.entries) assertEquals(position, AddressBarPosition.fromId(position.id))
        assertEquals(BOTTOM, AddressBarPosition.fromId(null))
        assertEquals(BOTTOM, AddressBarPosition.fromId("from_the_future"))
    }

    @Test
    fun swipesCountTowardsThePageOnly() {
        fun counts(dx: Float, dy: Float) =
            AddressBarPosition.entries.filter { it.isSwipeToPage(dx, dy, threshold = 16f) }
        assertEquals(listOf(BOTTOM), counts(0f, -20f))
        assertEquals(listOf(TOP), counts(0f, 20f))
        assertEquals("too short", emptyList<AddressBarPosition>(), counts(0f, 15f))
        assertEquals("sideways switches tabs", emptyList<AddressBarPosition>(), counts(30f, 20f))
    }
}
