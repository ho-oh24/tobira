package io.github.hooh24.tobira.menu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuOrderTest {

    private val known = listOf("a", "b", "c", "d")

    @Test
    fun emptySavedOrderGivesDefaults() {
        assertEquals(known, MenuOrder.merge(emptyList(), known))
    }

    @Test
    fun savedOrderIsKept() {
        assertEquals(listOf("d", "b", "a", "c"), MenuOrder.merge(listOf("d", "b", "a", "c"), known))
    }

    @Test
    fun unknownAndDuplicateIdsAreDropped() {
        assertEquals(
            listOf("c", "a", "b", "d"),
            MenuOrder.merge(listOf("gone", "c", "a", "c", "", "old"), known),
        )
    }

    @Test
    fun newActionsAreAppendedInDefaultOrder() {
        assertEquals(listOf("b", "a", "c", "d"), MenuOrder.merge(listOf("b", "a"), known))
    }

    @Test
    fun visibleSkipsHiddenButKeepsUnhideable() {
        assertEquals(
            listOf("a", "c", "d"),
            MenuOrder.visible(known, hidden = setOf("b", "d"), unhideable = setOf("d")),
        )
    }

    @Test
    fun onlyWhatIsUsedOftenIsInTheMenuFromTheStart() {
        val shown = MenuAction.entries.map { it.id } - MenuItems.initiallyHidden(MenuAction.entries, emptySet())
        assertEquals(
            listOf(
                "forward", "bookmark", "quick_access", "find_in_page",
                "share", "add_to_home", "bookmark_list", "history",
                "downloads", "recently_closed", "private_tab", "night_mode",
                "desktop_mode", "ad_block", "settings",
            ),
            shown,
        )
        assertTrue(MenuToggle.entries.all { it.initiallyHidden })
    }

    @Test
    fun extensionsCanStandInForTheBrowsersOwnItems() {
        val replaced = setOf(MenuAction.BOOKMARK)
        assertEquals(setOf("bookmark", "reload"), MenuItems.initiallyHidden(listOf(MenuAction.BOOKMARK, MenuAction.RELOAD, MenuAction.SHARE), replaced))
    }

    @Test
    fun savedLayoutsKeepItemsThatAreNowOptional() {
        val saved = listOf("settings", "reload", "bookmark", "reader", "forward")
        val visible = MenuItems.visible(saved, hiddenIds = emptySet()).map { it.id }
        assertEquals(saved, visible.take(saved.size))
        assertFalse("text_zoom" in visible)
        assertFalse("reader" in MenuItems.visible(saved, hiddenIds = setOf("reader")).map { it.id })
    }

    @Test
    fun switchesNoLongerInTheMenuAreDropped() {
        val saved = listOf("toggle_home_logo", "history", "toggle_tab_list_button", "forward")
        assertEquals(listOf("history", "forward"), MenuItems.ordered(saved).map { it.id }.take(2))
    }

    @Test
    fun menuActionsHaveUniqueIdsAndSettingsCannotBeHidden() {
        val ids = MenuItems.defaultOrderIds
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.none { it.contains(',') })
        val visible = MenuItems.visible(emptyList(), hiddenIds = ids.toSet())
        assertEquals(listOf(MenuAction.SETTINGS), visible)
        // Saved order from an older build without "settings" still gets it, at the end.
        assertEquals(MenuAction.SETTINGS, MenuItems.ordered(listOf("history", "forward")).last())
        assertEquals(MenuAction.HISTORY, MenuItems.ordered(listOf("history", "forward")).first())
    }

    @Test
    fun findInPageReachesLayoutsSavedBeforeItExisted() {
        val ids = MenuItems.defaultOrderIds
        assertEquals(MenuAction.QUICK_ACCESS.ordinal + 1, MenuAction.FIND_IN_PAGE.ordinal)

        val saved = ids.filter { it != "find_in_page" }
        assertEquals(saved + "find_in_page", MenuItems.ordered(saved).map { it.id })
        assertTrue(MenuAction.FIND_IN_PAGE in MenuItems.visible(saved, hiddenIds = setOf("share")))
    }

    @Test
    fun downloadsReachLayoutsSavedBeforeTheyExisted() {
        val ids = MenuItems.defaultOrderIds
        assertEquals(ids.indexOf("history") + 1, ids.indexOf("downloads"))

        val saved = ids.filter { it != "downloads" }
        assertEquals(saved + "downloads", MenuItems.ordered(saved).map { it.id })
        assertTrue(MenuAction.DOWNLOADS in MenuItems.visible(saved, hiddenIds = setOf("history")))
    }

    @Test
    fun extensionItemsFollowTheItemTheyName() {
        fun item(id: String, after: MenuAction) = ExtensionMenuItem(id, icon = 0, label = 0, after = after)
        val ids = MenuItems.withExtensions(
            listOf(item("x", MenuAction.RELOAD), item("y", MenuAction.AD_BLOCK), item("z", MenuAction.RELOAD)),
        ).map { it.id }

        assertEquals(listOf("forward", "reload", "x", "z", "bookmark"), ids.take(5))
        assertEquals(listOf("ad_block", "y", "settings"), ids.takeLast(3))
        assertEquals(MenuAction.entries.map { it.id }, ids - setOf("x", "y", "z"))
    }
}
