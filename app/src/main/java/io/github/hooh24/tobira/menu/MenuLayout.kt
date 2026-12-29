package io.github.hooh24.tobira.menu

/**
 * The ≡ menu while it is being rearranged (#120): the items in it, and the ones taken out. The editor has them
 * all in one list of cells, with a separator in between as long as there are any of the latter (#173).
 */
class MenuLayout(savedOrder: List<String>, savedHidden: Set<String>) {
    private val shownItems = MenuItems.visible(savedOrder, savedHidden).toMutableList()
    private val removedItems = (MenuItems.ordered(savedOrder) - shownItems.toSet()).toMutableList()

    /** Hidden items this edition does not have; they stay hidden in the one that does. */
    private val unknownHidden = savedHidden - MenuItems.defaultOrderIds.toSet()

    val shown: List<MenuItem> get() = shownItems
    val removed: List<MenuItem> get() = removedItems

    /** To save as the order and the hidden ids. */
    val order: List<String> get() = (shownItems + removedItems).map { it.id }
    val hidden: Set<String> get() = unknownHidden + removedItems.map { it.id }

    /** The cell of the separator; the removed items come after it. */
    val separator: Int? get() = shownItems.size.takeIf { removedItems.isNotEmpty() }
    val cellCount: Int get() = cells().size

    /** Null for the separator, and outside. */
    fun itemAt(cell: Int): MenuItem? = cells().getOrNull(cell)

    /**
     * Moves an item to where another cell is now, which adds or removes it if the separator is on the way or is
     * that cell itself. False if there is no such item, or if it has to stay in the menu.
     */
    fun move(from: Int, to: Int): Boolean {
        val cells = cells().toMutableList()
        if (from !in cells.indices || to !in cells.indices) return false
        val item = cells.removeAt(from) ?: return false
        cells.add(to, item)
        val end = cells.indexOf(null).let { if (it < 0) cells.size else it }
        if (!item.hideable && to > end) return false
        replace(shownItems, cells.take(end))
        replace(removedItems, cells.drop(end + 1))
        return true
    }

    private fun cells(): List<MenuItem?> =
        if (removedItems.isEmpty()) shownItems else shownItems + null + removedItems

    private fun replace(items: MutableList<MenuItem>, by: List<MenuItem?>) {
        items.clear()
        by.filterNotNullTo(items)
    }

    /** Puts an item first among the removed ones. False for one that has to stay. */
    fun remove(index: Int): Boolean {
        if (!shownItems[index].hideable) return false
        removedItems.add(0, shownItems.removeAt(index))
        return true
    }

    /** Puts a removed item at the end of the menu. */
    fun add(item: MenuItem) {
        if (removedItems.remove(item)) shownItems.add(item)
    }
}
