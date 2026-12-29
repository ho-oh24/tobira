package io.github.hooh24.tobira.ui

import android.graphics.Canvas
import android.view.HapticFeedbackConstants
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import io.github.hooh24.tobira.theme.themeColor
import kotlin.math.abs
import kotlin.math.roundToInt
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.PrivateMode
import io.github.hooh24.tobira.databinding.ItemTabBarBinding
import io.github.hooh24.tobira.model.TabState

class TabBarAdapter(
    private val onSelectTab: (Int) -> Unit,
    private val onCloseTab: (Int) -> Unit,
    /** A dragged tab passed its neighbour (#57); called for every step of the drag. */
    private val onMoveTab: (from: Int, to: Int) -> Unit,
    /** The drag that moved tabs ended. */
    private val onMoveFinished: () -> Unit,
) : RecyclerView.Adapter<TabBarAdapter.TabViewHolder>() {

    private var tabs: MutableList<TabState> = mutableListOf()
    private var activeIndex: Int = 0
    /** A tab is being dragged: rebinding now would drop it, so updates wait for the drop. */
    private var dragging = false
    /** The tab beside the active one in a split (#100). */
    private var besideId: String? = null

    /** Where the bar is (#107). The list has to be given this adapter anew after a change. */
    var position = TabBarPosition.DEFAULT

    /** In dp, of tabs in a row (#146). */
    var tabWidth = TabWidth.DEFAULT
        set(value) {
            if (field == value) return
            field = value
            if (!dragging) notifyDataSetChanged()
        }

    /** In dp, of tabs in a row: as high as the bar (#162). */
    var tabHeight = BarHeight.TAB_BAR.default
        set(value) {
            if (field == value) return
            field = value
            if (!dragging) notifyDataSetChanged()
        }

    /** Id of the tab a finger is holding after a long press. */
    var heldTabId: String? = null
        private set

    fun submitTabs(newTabs: List<TabState>, newActiveIndex: Int, newBesideId: String?) {
        tabs = newTabs.toMutableList()
        activeIndex = newActiveIndex
        besideId = newBesideId
        if (!dragging) notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TabViewHolder {
        val binding = ItemTabBarBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        if (viewType == VIEW_TYPE_COLUMN) fitToColumn(binding)
        return TabViewHolder(binding)
    }

    override fun getItemViewType(position: Int): Int = if (this.position.isSide) VIEW_TYPE_COLUMN else VIEW_TYPE_ROW

    /** As wide as the bar at the side (#102), with the line to the next tab below it. */
    private fun fitToColumn(binding: ItemTabBarBinding) {
        val res = binding.root.resources
        binding.root.updateLayoutParams {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = res.getDimensionPixelSize(R.dimen.tab_bar_side_tab_height)
        }
        binding.tabItemLine.updateLayoutParams<FrameLayout.LayoutParams> {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = res.getDimensionPixelSize(R.dimen.tab_bar_line)
            gravity = Gravity.BOTTOM
        }
    }

    override fun onBindViewHolder(holder: TabViewHolder, position: Int) {
        // A swiped-away tab's view is rebound to another tab without being detached, so the
        // swipe's offset would otherwise stay on it.
        holder.itemView.translationY = 0f
        holder.itemView.alpha = 1f
        if (holder.itemViewType == VIEW_TYPE_ROW) {
            fitToHeight(holder.binding, tabHeight)
            fitToWidth(holder.binding, tabWidth)
        }
        holder.bind(tabs[position], position == activeIndex)
    }

    /**
     * With the bar below the page, swiping a tab down closes it, like its × button (#49); up is for
     * the tab list (#114). Long-pressing one and dragging it left or right moves it (#57); dragging it
     * up out of the bar is up to [TabBarRow] (#100). [TabBarPosition] has the directions elsewhere.
     */
    fun attachTouchGestures(recycler: RecyclerView) {
        ItemTouchHelper(TabTouchCallback()).attachToRecyclerView(recycler)
    }

    private inner class TabTouchCallback : ItemTouchHelper.SimpleCallback(0, 0) {
        private var moved = false

        override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int =
            makeMovementFlags(position.moveDirections, position.closeDirection)

        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder,
        ): Boolean {
            val from = viewHolder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || from == to) return false
            tabs.add(to, tabs.removeAt(from))
            activeIndex = when {
                activeIndex == from -> to
                from < activeIndex && to >= activeIndex -> activeIndex - 1
                from > activeIndex && to <= activeIndex -> activeIndex + 1
                else -> activeIndex
            }
            notifyItemMoved(from, to)
            moved = true
            onMoveTab(from, to)
            return true
        }

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)
            heldTabId = viewHolder?.takeIf { actionState == ItemTouchHelper.ACTION_STATE_DRAG }
                ?.let { tabs.getOrNull(it.bindingAdapterPosition)?.id }
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                dragging = true
                moved = false
                viewHolder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                viewHolder.itemView.alpha = DRAG_ALPHA
            }
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
            val pos = viewHolder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onCloseTab(pos)
            } else {
                notifyDataSetChanged()
            }
        }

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
            if (actionState != ItemTouchHelper.ACTION_STATE_SWIPE) return
            val height = viewHolder.itemView.height.takeIf { it > 0 } ?: return
            viewHolder.itemView.alpha = (1f - abs(dY) / height).coerceIn(0f, 1f)
        }

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            viewHolder.itemView.alpha = 1f
            if (!dragging) return
            dragging = false
            if (moved) {
                moved = false
                onMoveFinished()
            } else {
                // Updates that arrived during the drag.
                recyclerView.post { notifyDataSetChanged() }
            }
        }
    }

    override fun getItemCount(): Int = tabs.size

    companion object {
        private const val DRAG_ALPHA = 0.85f
        private const val CLOSE_BUTTON_DP = 28
        private const val VIEW_TYPE_ROW = 0
        private const val VIEW_TYPE_COLUMN = 1

        fun fitToHeight(binding: ItemTabBarBinding, heightDp: Int) {
            val density = binding.root.resources.displayMetrics.density
            val height = (heightDp * density).roundToInt()
            if (binding.root.layoutParams.height == height) return
            binding.root.updateLayoutParams { this.height = height }
            binding.btnCloseTab.updateLayoutParams { this.height = minOf(height, (CLOSE_BUTTON_DP * density).toInt()) }
        }

        /** Narrow tabs only have room for the icon (#146). Swiping still closes them. */
        fun fitToWidth(binding: ItemTabBarBinding, widthDp: Int) {
            val density = binding.root.resources.displayMetrics.density
            fun px(dp: Int) = (dp * density).toInt()
            val iconOnly = TabWidth.isIconOnly(widthDp)
            if (binding.root.layoutParams.width != px(widthDp)) binding.root.updateLayoutParams { width = px(widthDp) }
            if (binding.txtTabTitle.isVisible != iconOnly) return
            binding.txtTabTitle.isVisible = !iconOnly
            binding.btnCloseTab.isVisible = !iconOnly
            binding.tabItemContent.gravity = if (iconOnly) Gravity.CENTER else Gravity.CENTER_VERTICAL
            binding.tabItemContent.updatePaddingRelative(
                start = if (iconOnly) 0 else px(8),
                end = if (iconOnly) 0 else px(2),
            )
            binding.imgFavicon.updateLayoutParams<LinearLayout.LayoutParams> { marginEnd = if (iconOnly) 0 else px(6) }
        }
    }

    inner class TabViewHolder(
        val binding: ItemTabBarBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        init {
            binding.tabItemRoot.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onSelectTab(pos)
            }
            binding.btnCloseTab.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onCloseTab(pos)
            }
        }

        fun bind(tab: TabState, isActive: Boolean) {
            val ctx = binding.root.context
            binding.txtTabTitle.text = if (PrivateMode.hidesTitle(tab, tabs.getOrNull(activeIndex))) {
                ctx.getString(R.string.private_tab_title)
            } else {
                tab.displayTitle(ctx.getString(R.string.new_tab_title))
            }

            // Without a title to read out.
            binding.tabItemRoot.contentDescription =
                if (binding.txtTabTitle.isVisible) null else binding.txtTabTitle.text

            binding.imgFavicon.showTabFavicon(
                tab.favicon,
                tab.isPrivate,
                globeColor = ctx.getColor(if (isActive) R.color.text_primary else R.color.text_muted),
            )

            binding.tabItemRoot.setBackgroundColor(
                when {
                    tab.isPrivate && (isActive || tab.id == besideId) -> ctx.getColor(R.color.bg_private_active)
                    tab.isPrivate -> ctx.getColor(R.color.bg_private)
                    isActive || tab.id == besideId -> ctx.themeColor(R.attr.themeTabActive)
                    else -> ctx.themeColor(R.attr.themeBar)
                },
            )
            binding.txtTabTitle.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (isActive) R.color.text_strong else R.color.text_secondary,
                ),
            )
            binding.btnCloseTab.imageTintList = ContextCompat.getColorStateList(
                ctx,
                if (isActive) R.color.text_primary else R.color.text_muted,
            )
        }
    }
}
