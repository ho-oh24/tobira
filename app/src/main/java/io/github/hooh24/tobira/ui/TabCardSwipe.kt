package io.github.hooh24.tobira.ui

import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView

/** Swiping a tab card up or down closes its tab (#103); short of that the card goes back. */
internal class TabCardSwipe(
    private val density: Float,
    private val onClose: (tabId: String) -> Unit,
) : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.UP or ItemTouchHelper.DOWN) {

    override fun isLongPressDragEnabled(): Boolean = false

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder,
    ): Boolean = false

    override fun getSwipeThreshold(viewHolder: RecyclerView.ViewHolder): Float = DISMISS_FRACTION

    /** The default closes the tab on a slow, short drag already. */
    override fun getSwipeEscapeVelocity(defaultValue: Float): Float = FLING_VELOCITY_DP * density

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        (viewHolder as? TabCardAdapter.CardHolder)?.tabId?.let(onClose)
    }

    private companion object {
        /** Of the row's height. */
        const val DISMISS_FRACTION = 0.2f
        const val FLING_VELOCITY_DP = 400f
    }
}
