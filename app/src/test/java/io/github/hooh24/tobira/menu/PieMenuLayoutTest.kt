package io.github.hooh24.tobira.menu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs in every edition, so it only counts on the browser's own items. */
class PieMenuLayoutTest {
    private val context = PieContext.IMAGE_LINK
    private val ids = PieItems.defaultOrder(context).map { it.id }

    private fun layout(order: List<String> = emptyList(), hidden: Set<String> = emptySet()) =
        PieMenuLayout(context, SavedPieMenu(order, hidden))

    /** What the pie menu shows once [layout] is saved. */
    private fun saved(layout: PieMenuLayout) = PieItems.visible(layout.context, layout.toSaved()).map { it.id }

    @Test
    fun defaultOrders() {
        val expected = mapOf(
            PieContext.LINK to listOf("copy_link", "open_new_tab", "open_background"),
            PieContext.IMAGE to listOf("save_image", "copy_image_url"),
            PieContext.IMAGE_LINK to
                listOf("save_image", "copy_image_url", "copy_link", "open_new_tab", "open_background"),
            PieContext.SPLIT to listOf("split_end", "split_swap", "split_turn"),
            PieContext.ADDRESS_BAR to listOf("copy_url", "paste", "paste_and_go"),
        )
        assertEquals(PieContext.entries.toSet(), expected.keys)
        for ((context, own) in expected) {
            assertEquals(own, PieItems.withExtensions(context, emptyList()).map { it.id })
            val shown = PieItems.visible(context, SavedPieMenu())
            assertEquals(PieItems.defaultOrder(context), shown)
            assertEquals(own, shown.filterIsInstance<PieAction>().map { it.id })
        }
    }

    @Test
    fun extensionItemsFollowTheirItemInEveryPieMenuThatHasIt() {
        val item = ExtensionPieItem("extra", 1, 2, shortLabel = 3, shortLabelInImageLink = 4, after = PieAction.COPY_LINK)
        fun order(context: PieContext) = PieItems.withExtensions(context, listOf(item)).map { it.id }

        assertEquals(listOf("copy_link", "extra", "open_new_tab", "open_background"), order(PieContext.LINK))
        assertEquals(listOf("save_image", "copy_image_url"), order(PieContext.IMAGE))
        assertEquals(
            listOf("save_image", "copy_image_url", "copy_link", "extra", "open_new_tab", "open_background"),
            order(PieContext.IMAGE_LINK),
        )
        assertEquals(3, item.shortLabel(PieContext.LINK))
        assertEquals(4, item.shortLabel(PieContext.IMAGE_LINK))
    }

    @Test
    fun idsCanBeSavedAndAreNotUsedTwice() {
        for (context in PieContext.entries) {
            val known = PieItems.defaultOrder(context).map { it.id }
            assertEquals(known.distinct(), known)
            assertTrue(known.all { Regex("[a-z_]+").matches(it) })
        }
        assertEquals(listOf("link", "image", "image_link", "split", "address_bar"), PieContext.entries.map { it.id })
    }

    @Test
    fun movingChangesTheSavedOrder() {
        val layout = layout(hidden = setOf("open_new_tab"))
        layout.move(0, 2)
        assertEquals(listOf(ids[1], ids[2], ids[0]), saved(layout).take(3))
        layout.move(2, 0)
        assertEquals(ids - "open_new_tab", saved(layout))
    }

    @Test
    fun removedItemsComeBackAtTheEnd() {
        val layout = layout()
        assertTrue(layout.remove(PieAction.SAVE_IMAGE))
        assertFalse(layout.remove(PieAction.SAVE_IMAGE))
        assertEquals(listOf<PieItem>(PieAction.SAVE_IMAGE), layout.removed)
        assertEquals(ids - "save_image", saved(layout))
        assertEquals(setOf("save_image"), layout.toSaved().hidden)

        layout.add(PieAction.SAVE_IMAGE)
        assertEquals(ids - "save_image" + "save_image", saved(layout))
        assertEquals(emptySet<String>(), layout.toSaved().hidden)
    }

    @Test
    fun theLastItemStays() {
        for (context in PieContext.entries) {
            val layout = PieMenuLayout(context, SavedPieMenu())
            layout.shown.toList().forEach { layout.remove(it) }
            val last = layout.shown.single()
            assertFalse(layout.canRemove(last))
            assertFalse(layout.remove(last))
            assertEquals(listOf(last.id), saved(layout))
        }
    }

    @Test
    fun aSplitCanAlwaysBeEnded() {
        val layout = PieMenuLayout(PieContext.SPLIT, SavedPieMenu(hidden = setOf("split_end", "split_swap")))
        assertEquals(listOf<PieItem>(PieAction.SPLIT_END, PieAction.SPLIT_TURN), layout.shown)
        assertFalse(layout.canRemove(PieAction.SPLIT_END))
        assertFalse(layout.remove(PieAction.SPLIT_END))
        assertTrue(layout.canRemove(PieAction.SPLIT_TURN))
    }

    @Test
    fun itemsMissingFromASavedOrderAreAppended() {
        val old = (ids - "copy_link").reversed()
        assertEquals(old + "copy_link", layout(order = old).shown.map { it.id })
    }

    @Test
    fun itemsOfAnotherEditionStayHidden() {
        val layout = layout(order = listOf("elsewhere", "copy_link"), hidden = setOf("elsewhere", "save_image"))
        assertEquals("copy_link", layout.shown.first().id)
        assertEquals(setOf("elsewhere", "save_image"), layout.toSaved().hidden)
        layout.add(PieAction.SAVE_IMAGE)
        assertEquals(setOf("elsewhere"), layout.toSaved().hidden)
    }

    @Test
    fun neverEmptyEvenIfAnotherEditionHidEverythingThisOneHas() {
        val layout = layout(hidden = ids.toSet() + "elsewhere")
        assertEquals(ids, layout.shown.map { it.id })
        assertEquals(emptyList<PieItem>(), layout.removed)
        assertEquals(setOf("elsewhere"), layout.toSaved().hidden)
    }
}
