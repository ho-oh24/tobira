package io.github.hooh24.tobira.menu

/** The pie menu of [context] while it is being rearranged (#121): its items, and the ones taken out. */
class PieMenuLayout(val context: PieContext, saved: SavedPieMenu) {
    private val shownItems = PieItems.visible(context, saved).toMutableList()
    private val removedItems = (PieItems.ordered(context, saved.order) - shownItems.toSet()).toMutableList()

    /** Hidden items this edition does not have; they stay hidden in the one that does. */
    private val unknownHidden = saved.hidden - PieItems.defaultOrder(context).map { it.id }.toSet()

    val shown: List<PieItem> get() = shownItems
    val removed: List<PieItem> get() = removedItems

    fun toSaved() = SavedPieMenu(
        order = (shownItems + removedItems).map { it.id },
        hidden = unknownHidden + removedItems.map { it.id },
    )

    fun move(from: Int, to: Int) {
        shownItems.add(to, shownItems.removeAt(from))
    }

    /** False for an item that has to stay, and for the last one. */
    fun canRemove(item: PieItem): Boolean = item.hideable && shownItems.size > 1

    fun remove(item: PieItem): Boolean {
        if (!canRemove(item) || !shownItems.remove(item)) return false
        removedItems.add(item)
        return true
    }

    /** Puts a removed item at the end of the menu. */
    fun add(item: PieItem) {
        if (removedItems.remove(item)) shownItems.add(item)
    }
}
