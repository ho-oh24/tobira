package io.github.hooh24.tobira.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.bottomsheet.BottomSheetBehavior
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.UrlResolver
import io.github.hooh24.tobira.databinding.ItemTabListBinding
import io.github.hooh24.tobira.databinding.SheetTabListBinding
import io.github.hooh24.tobira.model.TabState
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.theme.recreateItems
import io.github.hooh24.tobira.theme.reloadBackground
import io.github.hooh24.tobira.theme.themeColor

/**
 * The tab list, sliding up from the bottom. It has a single open position, so one short downward
 * swipe closes it (#76). The tabs show in one of two ways (#103):
 * - as a plain vertical list over the page area only: the tab bar below stays visible and usable (#78)
 * - as a horizontal row of cards with pictures of their pages, over the tab bar below too. The card in the
 *   middle is the selected tab, which comes to the front when the list closes.
 */
class TabListSheet(
    private val binding: SheetTabListBinding,
    /** The page area, which the list covers. */
    private val page: View,
    /** The tab bar while it is below the page area; the cards cover it as well. Null elsewhere (#107). */
    private val tabBarBelow: () -> View?,
    private val tabsProvider: () -> List<TabState>,
    private val activeIndexProvider: () -> Int,
    private val thumbnailFor: (tabId: String, url: String) -> Bitmap?,
    /** Draws the new tab page anew; it needs no tab showing it. Null if that is not possible yet. */
    private val newTabPicture: () -> Bitmap?,
    private val prefs: BrowserPrefs,
    private val onSelectTab: (Int) -> Unit,
    private val onCloseTab: (Int) -> Unit,
    private val onNewTab: () -> Unit,
    /** Offers to bring back the tab just closed; comes to the front while the list is on the screen (#155). */
    private val undoBanner: View,
    /** [isOnScreen] changed. */
    private val onScreenChanged: () -> Unit,
) {
    private val container = binding.root
    private val panel = binding.tabListPanel
    private val behavior = BottomSheetBehavior.from(panel)
    private val adapter = TabListAdapter(
        onSelect = { index ->
            close()
            onSelectTab(index)
        },
        onClose = { index -> onCloseTab(index) },
    )
    private val cardAdapter = TabCardAdapter(
        thumbnailFor = thumbnailFor,
        onSelect = { tabId ->
            val index = indexOf(tabId)
            if (index >= 0) {
                close()
                onSelectTab(index)
            }
        },
        onClose = ::closeTab,
    )
    private val rowsLayout = LinearLayoutManager(container.context)
    private val cardsLayout = LinearLayoutManager(container.context, LinearLayoutManager.HORIZONTAL, false)
    private var asCards = prefs.tabListAsCards
    private var open = false

    /** The tab the list stands at: the card in the middle, or the highlighted row. */
    private var selectedId: String? = null

    /** The tabs and the active one as of the last [update]. */
    private var shownIds: List<String> = emptyList()
    private var shownActiveId: String? = null

    /** The area the sheet was last fitted to, and whether that was for the cards. */
    private val fittedArea = Rect()
    private var fittedAsCards = false

    /** Where [undoBanner] belongs otherwise. */
    private val bannerHome = undoBanner.parent as ViewGroup
    private val bannerHomeParams = undoBanner.layoutParams

    init {
        binding.tabListRecycler.layoutManager = rowsLayout
        binding.tabListRecycler.adapter = adapter
        binding.tabStripRecycler.layoutManager = cardsLayout
        binding.tabStripRecycler.adapter = cardAdapter
        // No blinking when a card's picture arrives.
        (binding.tabStripRecycler.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        ItemTouchHelper(TabCardSwipe(container.resources.displayMetrics.density, ::closeTab))
            .attachToRecyclerView(binding.tabStripRecycler)
        binding.tabStripRecycler.onCenterChanged = { position ->
            val tabId = cardAdapter.tabIdAt(position)
            // The cards may still be gliding after a switch to the rows.
            if (asCards && tabId != null) {
                selectedId = tabId
                cardAdapter.select(tabId)
            }
        }
        binding.tabStripRecycler.onEmptyTap = { dismiss() }
        applyMode()
        binding.btnSheetMode.setOnClickListener {
            selectedId = landingTabId()
            asCards = !asCards
            prefs.tabListAsCards = asCards
            applyMode()
            update(animate = false)
            // A changed fit draws the picture itself.
            if (!fitToPage()) drawNewTabPicture()
            scrollToSelected()
        }
        // The page area grows once the keyboard is gone, and turns with the screen.
        page.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            container.post {
                // Also while it slides away: the address bar may be coming up with the keyboard.
                if (container.isVisible && fitToPage() && open && asCards) scrollToSelected()
            }
        }
        binding.btnSheetNewTab.setOnClickListener {
            close()
            onNewTab()
        }
        binding.tabListScrim.setOnClickListener { dismiss() }

        // Only the frame around the banner is a child of the sheet's layout for good: that goes on
        // using a child taken out of it until it is measured again.
        val bannerGap = (BANNER_GAP_DP * container.resources.displayMetrics.density).toInt()
        (binding.tabListBanner.layoutParams as CoordinatorLayout.LayoutParams).behavior =
            BannerAbovePanel(R.id.tabListPanel, bannerGap) { page.height - bannerGap }

        behavior.isHideable = true
        behavior.skipCollapsed = true
        behavior.state = BottomSheetBehavior.STATE_HIDDEN
        behavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                if (newState != BottomSheetBehavior.STATE_HIDDEN) return
                // Swiped down, unless it was being closed anyway.
                if (open) dismiss() else onHidden()
            }

            override fun onSlide(bottomSheet: View, slideOffset: Float) {
                val shown = (container.height - bottomSheet.top).toFloat() / bottomSheet.height.coerceAtLeast(1)
                binding.tabListScrim.alpha = shown.coerceIn(0f, 1f)
            }
        })
    }

    fun show() {
        if (open) return
        open = true
        shownIds = emptyList()
        shownActiveId = null
        selectedId = null
        // Differs after restoring a settings backup (#95).
        if (asCards != prefs.tabListAsCards) {
            asCards = prefs.tabListAsCards
            applyMode()
        }
        update(animate = false)
        if (!fitToPage()) drawNewTabPicture()
        scrollToSelected()
        if (container.visibility != View.VISIBLE) {
            binding.tabListScrim.alpha = 0f
            container.visibility = View.VISIBLE
            takeBanner()
            onScreenChanged()
        }
        // Slides up from the hidden position, which needs one layout pass first.
        container.doOnLayout {
            if (open) behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    fun refresh() = update(animate = true)

    /** Takes the colors of the color theme in use (#106). */
    fun refreshColors() {
        panel.reloadBackground(R.drawable.bg_tab_list_sheet)
        binding.tabListRecycler.recreateItems()
        binding.tabStripRecycler.recreateItems()
        if (open) {
            drawNewTabPicture()
            scrollToSelected()
        }
    }

    /** Shows the texts in the app's language, which has changed (#90). */
    fun refreshTexts() {
        applyMode()
        binding.tabListRecycler.recreateItems()
        binding.tabStripRecycler.recreateItems()
        if (open) update(animate = false)
    }

    /** [animate] moves the cards into place around a change; the list never animates. */
    private fun update(animate: Boolean) {
        val currentTabs = tabsProvider()
        val ids = currentTabs.map { it.id }
        val activeId = ids.getOrNull(activeIndexProvider())
        val selected = TabListSelection.afterChange(
            oldIds = shownIds,
            newIds = ids,
            selectedId = selectedId,
            oldActiveId = shownActiveId,
            activeId = activeId,
            byPosition = asCards,
        )
        val moved = ids != shownIds || selected != selectedId
        shownIds = ids
        shownActiveId = activeId
        selectedId = selected
        val context = container.context
        binding.txtSheetTitle.text = context.getString(R.string.tabs_sheet_title, currentTabs.size)
        if (asCards) {
            cardAdapter.submit(
                tabs = currentTabs,
                selectedId = selected,
                emptyTitle = context.getString(R.string.new_tab_title),
                animate = animate,
            )
            // Left alone otherwise: pages loading meanwhile must not disturb the scrolling.
            if (moved) scrollToSelected()
        } else {
            adapter.submit(currentTabs, ids.indexOf(selected))
        }
    }

    /** A tab's picture arrived or was replaced. */
    fun onThumbnailChanged(tabId: String) {
        if (open && asCards) cardAdapter.onThumbnailChanged(tabId)
    }

    private fun takeBanner() {
        if (undoBanner.parent !== bannerHome) return
        bannerHome.removeView(undoBanner)
        binding.tabListBanner.addView(
            undoBanner,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    private fun returnBanner() {
        if (undoBanner.parent !== binding.tabListBanner) return
        binding.tabListBanner.removeView(undoBanner)
        bannerHome.addView(undoBanner, 0, bannerHomeParams)
    }

    private fun closeTab(tabId: String) {
        val index = indexOf(tabId)
        if (index >= 0) onCloseTab(index)
    }

    private fun indexOf(tabId: String): Int = tabsProvider().indexOfFirst { it.id == tabId }

    private fun applyMode() {
        binding.tabStripRecycler.isVisible = asCards
        binding.tabListRecycler.isVisible = !asCards
        // Cards may be swiped out of the row, but rows must not scroll over the header.
        panel.clipChildren = !asCards
        // The sheet follows the nested scroller it finds, which must not be the hidden list.
        binding.tabListRecycler.isNestedScrollingEnabled = !asCards
        binding.btnSheetMode.setImageResource(if (asCards) R.drawable.ic_view_list else R.drawable.ic_view_cards)
        binding.btnSheetMode.contentDescription = container.context.getString(
            if (asCards) R.string.cd_tab_list_rows else R.string.cd_tab_list_cards,
        )
    }

    /**
     * Puts the sheet over the page area, and over the tab bar below with the cards, and fits its height
     * limit and the cards to that. Returns whether anything changed.
     */
    private fun fitToPage(): Boolean {
        val root = container.parent as? ViewGroup ?: return false
        if (page.width <= 0 || page.height <= 0) return false
        val area = Rect(0, 0, page.width, page.height)
        root.offsetDescendantRectToMyCoords(page, area)
        val tabBar = tabBarBelow()
        if (asCards && tabBar != null) {
            val bar = Rect(0, 0, tabBar.width, tabBar.height)
            root.offsetDescendantRectToMyCoords(tabBar, bar)
            area.bottom = maxOf(area.bottom, bar.bottom)
        }
        if (area == fittedArea && asCards == fittedAsCards) return false
        fittedArea.set(area)
        fittedAsCards = asCards

        container.updateLayoutParams<FrameLayout.LayoutParams> {
            width = area.width()
            height = area.height()
            leftMargin = area.left
            topMargin = area.top
        }
        // Leave some of the page visible to tap, however many tabs there are.
        val maxHeight = (area.height() * if (asCards) MAX_CARDS_HEIGHT_FRACTION else MAX_HEIGHT_FRACTION).toInt()
        behavior.maxHeight = maxHeight
        panel.requestLayout()
        if (!asCards) return true

        val res = container.resources
        val aroundPicture = res.getDimensionPixelSize(R.dimen.tab_strip_padding_top) +
            res.getDimensionPixelSize(R.dimen.tab_card_label_height)
        val aroundStrip = res.getDimensionPixelSize(R.dimen.tab_sheet_header_height) +
            res.getDimensionPixelSize(R.dimen.tab_sheet_divider_height) +
            res.getDimensionPixelSize(R.dimen.tab_sheet_padding_bottom)
        val size = TabCardSize.fit(
            pageWidth = page.width,
            pageHeight = page.height,
            maxImageHeight = maxHeight - aroundStrip - aroundPicture,
            minWidth = res.getDimensionPixelSize(R.dimen.tab_card_min_width),
        )
        cardAdapter.resizeCards(size.width)
        drawNewTabPicture()
        binding.tabStripRecycler.fitCards(
            rowWidth = area.width(),
            cardWidth = size.width,
            margin = res.getDimensionPixelSize(R.dimen.tab_card_margin),
        )
        binding.tabStripRecycler.updateLayoutParams { height = size.imageHeight + aroundPicture }
        return true
    }

    private fun drawNewTabPicture() {
        if (asCards) cardAdapter.showNewTabPicture(newTabPicture())
    }

    /** Goes to the selected tab: its card in the middle, its row near the top. */
    private fun scrollToSelected() {
        val index = shownIds.indexOf(selectedId)
        if (index < 0) return
        if (asCards) {
            binding.tabStripRecycler.jumpTo(index)
        } else {
            binding.tabListRecycler.stopScroll()
            val offset = ROWS_ABOVE_ACTIVE * ROW_HEIGHT_DP * container.resources.displayMetrics.density
            rowsLayout.scrollToPositionWithOffset(index, offset.toInt())
        }
    }

    /** The selected tab, or the one that will be once the cards stop moving. */
    private fun landingTabId(): String? {
        if (!asCards) return selectedId
        return cardAdapter.tabIdAt(binding.tabStripRecycler.landingPosition()) ?: selectedId
    }

    fun isShowing(): Boolean = open

    /** Still true while a closed list slides away, unlike [isShowing]. */
    fun isOnScreen(): Boolean = container.isVisible

    /** Index of the tab that comes to the front when the list closes; -1 while it is closed. */
    fun selectedIndex(): Int = if (open) landingTabId()?.let { indexOf(it) } ?: -1 else -1

    /** The cards are open: until they close, another tab may still be chosen, so none need be loaded. */
    fun isChoosing(): Boolean = open && asCards

    /** Closes the list and brings its selected tab to the front. */
    fun dismiss() {
        if (!open) return
        val index = selectedIndex()
        close()
        if (index >= 0) onSelectTab(index)
    }

    /** Closes the list only, for a caller that decides on the tab itself. */
    fun close() {
        if (!open) return
        open = false
        if (behavior.state == BottomSheetBehavior.STATE_HIDDEN) {
            onHidden()
        } else {
            behavior.state = BottomSheetBehavior.STATE_HIDDEN
        }
    }

    private fun onHidden() {
        container.visibility = View.GONE
        returnBanner()
        onScreenChanged()
    }

    private companion object {
        const val MAX_HEIGHT_FRACTION = 0.8f
        const val MAX_CARDS_HEIGHT_FRACTION = 0.92f
        const val ROW_HEIGHT_DP = 52

        /** As below the banners over the page. */
        const val BANNER_GAP_DP = 10
        const val ROWS_ABOVE_ACTIVE = 2
    }

    private class TabListAdapter(
        private val onSelect: (Int) -> Unit,
        private val onClose: (Int) -> Unit,
    ) : RecyclerView.Adapter<TabListAdapter.RowHolder>() {

        private var items: List<TabState> = emptyList()
        private var activeIndex: Int = 0

        fun submit(newItems: List<TabState>, newActiveIndex: Int) {
            items = newItems.toList()
            activeIndex = newActiveIndex
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
            val binding = ItemTabListBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
            return RowHolder(binding)
        }

        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            holder.bind(items[position], position == activeIndex)
        }

        override fun getItemCount(): Int = items.size

        inner class RowHolder(
            private val binding: ItemTabListBinding,
        ) : RecyclerView.ViewHolder(binding.root) {

            init {
                binding.tabListItemRoot.setOnClickListener {
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) onSelect(pos)
                }
                binding.btnClose.setOnClickListener {
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) onClose(pos)
                }
            }

            fun bind(tab: TabState, isActive: Boolean) {
                val ctx = binding.root.context
                binding.txtTitle.text = tab.displayTitle(ctx.getString(R.string.new_tab_title))
                val formattedUrl = UrlResolver.formatForAddressBar(tab.url)
                binding.txtUrl.text = formattedUrl
                binding.txtUrl.visibility = if (formattedUrl.isNotEmpty()) View.VISIBLE else View.GONE

                binding.imgFavicon.showTabFavicon(
                    tab.favicon,
                    tab.isPrivate,
                    globeColor = if (isActive) ctx.themeColor(R.attr.themeAccent) else ctx.getColor(R.color.text_muted),
                )

                binding.activeBar.visibility = if (isActive) View.VISIBLE else View.INVISIBLE
                binding.tabListItemRoot.setBackgroundColor(
                    if (isActive) ctx.themeColor(R.attr.themeTabActive) else Color.TRANSPARENT,
                )
            }
        }
    }
}
