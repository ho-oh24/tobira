package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ItemMenuEditTileBinding
import io.github.hooh24.tobira.databinding.SheetMenuBinding
import io.github.hooh24.tobira.menu.MenuItem
import io.github.hooh24.tobira.menu.MenuLayout
import io.github.hooh24.tobira.menu.MenuOrder
import io.github.hooh24.tobira.menu.MenuToggle
import io.github.hooh24.tobira.storage.BrowserPrefs

/**
 * Rearranges the ≡ menu in place (#120). Below a separator are the items that are not in it (#173): a tap adds
 * one at the end, × takes one out, and after a long press they can be dragged to anywhere on either side. Every
 * change is saved at once.
 */
internal class MenuEditor(
    /** The activity, not the sheet, whose theme would carry over to the dialog. */
    private val context: Context,
    private val binding: SheetMenuBinding,
    private val prefs: BrowserPrefs,
    onDone: () -> Unit,
) {
    private val rowGap = (ROW_GAP_DP * context.resources.displayMetrics.density).toInt()
    private val grid = binding.menuEditGrid
    private val adapter = CellAdapter()
    private val gridLayout = GridLayoutManager(context, MenuOrder.COLUMNS)
    private var layout = MenuLayout(emptyList(), emptySet())

    init {
        gridLayout.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int = if (position == layout.separator) MenuOrder.COLUMNS else 1
        }
        grid.layoutManager = gridLayout
        grid.adapter = adapter
        grid.addItemDecoration(RowGaps())
        ItemTouchHelper(DragCallback()).attachToRecyclerView(grid)
        binding.btnMenuEditReset.setOnClickListener { confirmReset() }
        binding.btnMenuEditDone.setOnClickListener { onDone() }
    }

    @SuppressLint("NotifyDataSetChanged")
    fun load() {
        layout = MenuLayout(prefs.menuOrder, prefs.menuHidden)
        grid.minimumHeight = largestHeight()
        adapter.notifyDataSetChanged()
    }

    /**
     * With a row on either side of the separator that is not full. If the card did not have room for that from the
     * start, all tiles would move under the finger whenever there came to be one row more or less.
     */
    private fun largestHeight(): Int {
        val resources = context.resources
        val items = layout.shown.size + layout.removed.size
        val rows = (items + MenuOrder.COLUMNS - 1) / MenuOrder.COLUMNS + 1
        return rows * (resources.getDimensionPixelSize(R.dimen.menu_edit_tile_height) + rowGap) +
            resources.getDimensionPixelSize(R.dimen.menu_edit_separator_height) + rowGap
    }

    private fun save() {
        prefs.menuOrder = layout.order
        prefs.menuHidden = layout.hidden
    }

    private fun confirmReset() {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.menu_edit_reset_title)
            .setPositiveButton(R.string.action_ok) { _, _ ->
                prefs.resetMenuLayout()
                load()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    /** × on an item in the menu: to the other side of the separator. */
    private fun remove(holder: TileHolder) {
        val from = holder.bindingAdapterPosition
        if (from !in layout.shown.indices) return
        val end = layout.shown.size
        val hadSeparator = layout.separator != null
        val anchor = otherThan(holder)
        if (!layout.remove(from)) return
        save()
        if (!hadSeparator) adapter.notifyItemInserted(end)
        adapter.notifyItemMoved(from, end)
        moved(holder, end, anchor)
    }

    /** To the end of the menu. */
    private fun add(holder: TileHolder) {
        val from = holder.bindingAdapterPosition
        val separator = layout.separator ?: return
        val item = layout.itemAt(from) ?: return
        if (from < separator) return
        val anchor = otherThan(holder)
        layout.add(item)
        save()
        adapter.notifyItemMoved(from, separator)
        if (layout.separator == null) adapter.notifyItemRemoved(separator + 1)
        moved(holder, separator, anchor)
    }

    private fun moved(holder: TileHolder, to: Int, anchor: Pair<RecyclerView.ViewHolder, Int>?) {
        bindSide(holder, to)
        val (other, top) = anchor ?: return
        // The new position, which the holder only has after the next layout.
        val position = other.bindingAdapterPosition
        if (position != RecyclerView.NO_POSITION) gridLayout.scrollToPositionWithOffset(position, top)
    }

    /**
     * What to keep in place when the tile of [holder] goes elsewhere, and where that is. The grid would follow
     * its first tile, so it only has to be told if it is that one that goes.
     */
    private fun otherThan(holder: TileHolder): Pair<RecyclerView.ViewHolder, Int>? {
        if (grid.getChildAt(0) !== holder.itemView) return null
        val other = grid.getChildAt(1) ?: return null
        val top = gridLayout.getDecoratedTop(other) - grid.paddingTop
        return grid.getChildViewHolder(other) to top
    }

    /** What sets the items in the menu apart from the others. */
    private fun bindSide(holder: TileHolder, position: Int) {
        val item = layout.itemAt(position) ?: return
        val shown = position in layout.shown.indices
        val badge = holder.binding.btnMenuTileBadge
        badge.isVisible = !shown || item.hideable
        badge.setImageResource(if (shown) R.drawable.ic_remove_badge else R.drawable.ic_add_badge)
        badge.contentDescription = context.getString(
            if (shown) R.string.cd_menu_edit_remove else R.string.cd_menu_edit_add,
            context.getString(fullLabel(item)),
        )
        holder.binding.tile.root.isClickable = !shown
    }

    /** A switch has only a short one on its tile. */
    private fun fullLabel(item: MenuItem): Int = if (item is MenuToggle) item.contentDescription else item.label

    private class TileHolder(val binding: ItemMenuEditTileBinding) : RecyclerView.ViewHolder(binding.root)

    private class SeparatorHolder(view: View) : RecyclerView.ViewHolder(view)

    /** The items in the menu, and below the separator those that can be added. */
    private inner class CellAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        override fun getItemCount(): Int = layout.cellCount

        override fun getItemViewType(position: Int): Int =
            if (position == layout.separator) TYPE_SEPARATOR else TYPE_ITEM

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(context)
            if (viewType == TYPE_SEPARATOR) {
                return SeparatorHolder(inflater.inflate(R.layout.item_menu_edit_separator, parent, false))
            }
            val holder = TileHolder(ItemMenuEditTileBinding.inflate(inflater, parent, false))
            holder.binding.tile.root.setOnClickListener { add(holder) }
            holder.binding.btnMenuTileBadge.setOnClickListener {
                if (holder.bindingAdapterPosition in layout.shown.indices) remove(holder) else add(holder)
            }
            return holder
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = layout.itemAt(position) ?: return
            val b = (holder as TileHolder).binding
            b.tile.icMenuTile.setImageResource(item.icon)
            b.tile.txtMenuTile.setText(item.label)
            bindSide(holder, position)
        }
    }

    private inner class DragCallback : ItemTouchHelper.SimpleCallback(
        ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
        0,
    ) {
        override fun getDragDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int =
            if (viewHolder is TileHolder) super.getDragDirs(recyclerView, viewHolder) else 0

        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder,
        ): Boolean {
            val from = viewHolder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            val hadSeparator = layout.separator != null
            if (!layout.move(from, to)) return false
            adapter.notifyItemMoved(from, to)
            // The last one that could be added is in the menu now.
            if (hadSeparator && layout.separator == null) adapter.notifyItemRemoved(layout.shown.size)
            bindSide(viewHolder as TileHolder, to)
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)
            // Let go; clearView only follows once the tile is in its place.
            if (actionState == ItemTouchHelper.ACTION_STATE_IDLE) save()
            if (actionState != ItemTouchHelper.ACTION_STATE_DRAG || viewHolder == null) return
            ViewCompat.performHapticFeedback(viewHolder.itemView, HapticFeedbackConstantsCompat.DRAG_START)
            // In front of the others, which show through a flat one.
            (viewHolder as TileHolder).binding.tile.root.setBackgroundResource(R.drawable.bg_menu_tile)
            viewHolder.itemView.animate().scaleX(DRAG_SCALE).scaleY(DRAG_SCALE).setDuration(SCALE_MS).start()
        }

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            viewHolder.itemView.animate().cancel()
            viewHolder.itemView.scaleX = 1f
            viewHolder.itemView.scaleY = 1f
            (viewHolder as TileHolder).binding.tile.root.setBackgroundResource(R.drawable.bg_menu_tile_flat)
        }
    }

    private inner class RowGaps : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            // The same for every row: tiles moving between rows of different heights keep a wrong one.
            outRect.top = rowGap
        }
    }

    private companion object {
        const val TYPE_ITEM = 0
        const val TYPE_SEPARATOR = 1
        const val DRAG_SCALE = 1.1f
        const val SCALE_MS = 100L
        const val ROW_GAP_DP = 6f
    }
}
