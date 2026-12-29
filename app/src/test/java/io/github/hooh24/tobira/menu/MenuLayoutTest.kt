package io.github.hooh24.tobira.menu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuLayoutTest {
    private val ids = MenuItems.visible(emptyList(), emptySet()).map { it.id }

    /** What the user has to add. */
    private val optional = MenuItems.defaultOrderIds - ids.toSet()

    private fun inDefaultOrder(ids: Collection<String>) = MenuItems.defaultOrderIds.filter { it in ids }

    private fun saved(layout: MenuLayout) = MenuItems.visible(layout.order, layout.hidden).map { it.id }

    @Test
    fun startsWithWhatTheMenuShows() {
        val layout = MenuLayout(emptyList(), setOf("share", "history"))
        assertEquals(ids - setOf("share", "history"), layout.shown.map { it.id })
        assertEquals(inDefaultOrder(optional + "share" + "history"), layout.removed.map { it.id })
    }

    @Test
    fun movingChangesTheSavedOrder() {
        val layout = MenuLayout(emptyList(), setOf("share"))
        layout.move(0, 2)
        assertEquals(listOf(ids[1], ids[2], ids[0]), saved(layout).take(3))
        layout.move(2, 0)
        assertEquals(ids - "share", saved(layout))
    }

    @Test
    fun removedItemsComeBackAtTheEnd() {
        val layout = MenuLayout(emptyList(), emptySet())
        assertTrue(layout.remove(ids.indexOf("share")))
        assertEquals(ids - "share", saved(layout))
        assertEquals(optional.toSet() + "share", layout.hidden)

        layout.add(MenuAction.SHARE)
        assertEquals(ids - "share" + "share", saved(layout))
        assertEquals(optional.toSet(), layout.hidden)
    }

    @Test
    fun removedItemsComeRightAfterTheSeparator() {
        val layout = MenuLayout(emptyList(), emptySet())
        assertEquals(ids.size, layout.separator)
        assertNull(layout.itemAt(ids.size))
        assertEquals(MenuItems.defaultOrderIds.size + 1, layout.cellCount)

        layout.remove(0)
        assertEquals(ids.size - 1, layout.separator)
        assertEquals(ids[0], layout.itemAt(ids.size)?.id)
    }

    @Test
    fun movingAcrossTheSeparatorAddsAndRemoves() {
        val layout = MenuLayout(emptyList(), emptySet())
        // Onto the separator from below: at the end of the menu.
        val first = layout.removed.first()
        assertTrue(layout.move(ids.size + 1, ids.size))
        assertEquals(first, layout.shown.last())
        assertFalse(first.id in layout.hidden)
        // And back.
        assertTrue(layout.move(ids.size, ids.size + 1))
        assertEquals(first, layout.removed.first())
        assertEquals(ids, layout.shown.map { it.id })
        // Straight to somewhere on the other side.
        assertTrue(layout.move(ids.size + 1, 2))
        assertEquals(first, layout.shown[2])
        assertTrue(layout.move(0, layout.cellCount - 1))
        assertEquals(ids[0], layout.removed.last().id)
    }

    @Test
    fun settingsAreNotMovedAcrossTheSeparator() {
        val layout = MenuLayout(emptyList(), emptySet())
        val settings = layout.shown.indexOf(MenuAction.SETTINGS)
        assertFalse(layout.move(settings, ids.size))
        assertFalse(layout.move(settings, ids.size + 1))
        assertEquals(ids, layout.shown.map { it.id })
        assertTrue(layout.move(settings, 0))
    }

    @Test
    fun theSeparatorGoesWithTheLastRemovedItem() {
        val layout = MenuLayout(MenuItems.defaultOrderIds, setOf("share"))
        assertFalse(layout.move(layout.separator!!, 0))
        assertTrue(layout.move(layout.cellCount - 1, 0))
        assertNull(layout.separator)
        assertEquals(MenuItems.defaultOrderIds.size, layout.cellCount)
        assertFalse(layout.move(0, layout.cellCount))
    }

    @Test
    fun optionalItemsAreOnlyInTheMenuOnceAdded() {
        // Also in a layout saved before there were any.
        val layout = MenuLayout(ids, emptySet())
        assertEquals(ids, layout.shown.map { it.id })

        layout.add(MenuToggle.BACKGROUND_PLAYBACK)
        layout.add(MenuAction.DISPLAY_MODE)
        val added = listOf("toggle_background_playback", "display_mode")
        assertEquals(ids + added, saved(layout))
        assertEquals(optional.toSet() - added.toSet(), layout.hidden)
    }

    @Test
    fun settingsStay() {
        val layout = MenuLayout(emptyList(), setOf("settings"))
        assertFalse(layout.remove(layout.shown.indexOf(MenuAction.SETTINGS)))
        assertTrue(MenuAction.SETTINGS in layout.shown)
    }

    @Test
    fun itemsOfAnotherEditionStayHidden() {
        assertEquals(optional.toSet() + "elsewhere" + "share", MenuLayout(emptyList(), setOf("elsewhere", "share")).hidden)
    }
}
