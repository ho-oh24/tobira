package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.UrlResolver
import io.github.hooh24.tobira.databinding.ItemQuickAccessBinding
import io.github.hooh24.tobira.model.BookmarkItem
import kotlin.math.hypot

/**
 * Quick access tiles. A held tile can be dragged to another place (#98); letting go of it without
 * having moved it opens its actions.
 */
class QuickAccessAdapter(
    private val iconFor: (BookmarkItem) -> Bitmap?,
    private val onClickItem: (BookmarkItem) -> Unit,
    private val onHoldItem: (BookmarkItem) -> Unit,
    private val onReordered: (List<BookmarkItem>) -> Unit,
) : RecyclerView.Adapter<QuickAccessAdapter.TileHolder>() {

    private val items = mutableListOf<BookmarkItem>()
    private val touchHelper = ItemTouchHelper(DragCallback())

    /** Titles lie on a picture, so they need more contrast. */
    private var overPicture = false

    /** Puts the tiles below [header]; only those in view are created, as there may be thousands (#89). */
    fun attachTo(recycler: RecyclerView, header: RecyclerView.Adapter<*>) {
        recycler.adapter = ConcatAdapter(header, this)
        touchHelper.attachToRecyclerView(recycler)
    }

    @SuppressLint("NotifyDataSetChanged")
    fun submit(newItems: List<BookmarkItem>, overPicture: Boolean) {
        items.clear()
        items.addAll(newItems)
        this.overPicture = overPicture
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TileHolder {
        val binding = ItemQuickAccessBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return TileHolder(binding)
    }

    override fun onBindViewHolder(holder: TileHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class TileHolder(
        private val binding: ItemQuickAccessBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: BookmarkItem) {
            showIcon(binding.txtQuickAccessInitial, binding.imgQuickAccessIcon, item, iconFor(item))
            val title = binding.txtQuickAccessTitle
            title.text = labelOf(item)
            title.setTextColor(title.context.getColor(if (overPicture) R.color.text_on_picture else R.color.text_secondary))
            if (overPicture) {
                title.setShadowLayer(SHADOW_RADIUS_PX, 0f, 1f, title.context.getColor(R.color.shadow_on_picture))
            } else {
                title.setShadowLayer(0f, 0f, 0f, 0)
            }

            binding.root.setOnClickListener { onClickItem(item) }
            binding.root.setOnLongClickListener {
                touchHelper.startDrag(this)
                true
            }
            // Accessibility services hold a tile without a finger to drag it.
            ViewCompat.replaceAccessibilityAction(
                binding.root,
                AccessibilityActionCompat.ACTION_LONG_CLICK,
                binding.root.context.getString(R.string.action_edit),
            ) { _, _ ->
                onHoldItem(item)
                true
            }
        }
    }

    private inner class DragCallback : ItemTouchHelper.SimpleCallback(
        ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
        0,
    ) {
        private var held: RecyclerView.ViewHolder? = null
        private var moved = false
        private var reordered = false

        /** Tiles start it themselves, so that letting go does not count as a tap. */
        override fun isLongPressDragEnabled(): Boolean = false

        override fun canDropOver(
            recyclerView: RecyclerView,
            current: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder,
        ): Boolean = target is TileHolder

        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder,
        ): Boolean {
            val from = viewHolder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from !in items.indices || to !in items.indices) return false
            items.add(to, items.removeAt(from))
            notifyItemMoved(from, to)
            reordered = true
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

        override fun onChildDraw(
            c: Canvas,
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            dX: Float,
            dY: Float,
            actionState: Int,
            isCurrentlyActive: Boolean,
        ) {
            super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            val slop = ViewConfiguration.get(recyclerView.context).scaledTouchSlop
            if (isCurrentlyActive && hypot(dX, dY) > slop) moved = true
        }

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                held = viewHolder
                moved = false
                reordered = false
                viewHolder.itemView.animate().scaleX(DRAG_SCALE).scaleY(DRAG_SCALE).setDuration(SCALE_MS).start()
                return
            }
            // Let go.
            val item = held?.let { items.getOrNull(it.bindingAdapterPosition) }
            held = null
            if (reordered) {
                onReordered(items.toList())
            } else if (!moved && item != null) {
                onHoldItem(item)
            }
        }

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            viewHolder.itemView.animate().cancel()
            viewHolder.itemView.scaleX = 1f
            viewHolder.itemView.scaleY = 1f
        }
    }

    companion object {
        private const val DRAG_SCALE = 1.1f
        private const val SCALE_MS = 100L
        private const val SHADOW_RADIUS_PX = 6f

        fun labelOf(item: BookmarkItem): String =
            item.title.ifBlank { UrlResolver.extractHost(item.url).ifBlank { item.url } }

        /** Stands for an item without an icon. */
        fun initialOf(item: BookmarkItem): String = labelOf(item).trim().ifBlank { "?" }.substring(0, 1).uppercase()

        /** Shows [icon] on a tile, or the first letter of the item's name without one. */
        fun showIcon(initialView: TextView, iconView: ImageView, item: BookmarkItem, icon: Bitmap?) {
            initialView.text = if (icon != null) "" else initialOf(item)
            iconView.isVisible = icon != null
            iconView.setImageDrawable(
                icon?.let {
                    RoundedBitmapDrawableFactory.create(iconView.resources, it).apply {
                        cornerRadius = iconView.resources.getDimension(R.dimen.quick_access_tile_radius)
                    }
                },
            )
        }
    }
}
