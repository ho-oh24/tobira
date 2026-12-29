package io.github.hooh24.tobira.ui

import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.UrlResolver
import io.github.hooh24.tobira.databinding.ItemTabCardBinding
import io.github.hooh24.tobira.model.TabState

/** Tabs as cards with a picture of their page (#103). */
class TabCardAdapter(
    private val thumbnailFor: (tabId: String, url: String) -> Bitmap?,
    private val onSelect: (tabId: String) -> Unit,
    private val onClose: (tabId: String) -> Unit,
) : RecyclerView.Adapter<TabCardAdapter.CardHolder>() {

    /** What a card shows of its tab; [TabState] itself changes in place. */
    internal data class Card(
        val id: String,
        val url: String,
        val title: String,
        val favicon: Bitmap?,
        /** Shows the new tab page, not just a blank page still waiting for its URL (#27). */
        val newTabPage: Boolean,
        val isPrivate: Boolean,
    )

    private var cards: List<Card> = emptyList()
    private var cardWidth = 0
    private var selectedId: String? = null
    /** The new tab page looks the same in every tab (#112). */
    private var newTabPicture: Bitmap? = null
    private val attachedHolders = HashSet<CardHolder>()
    /** Also those bound ahead of being scrolled to. */
    private val boundHolders = HashSet<CardHolder>()

    /** With [animate] only the cards that changed are touched, and the others move into place. */
    fun submit(tabs: List<TabState>, selectedId: String?, emptyTitle: String, animate: Boolean) {
        val old = cards
        val new = tabs.map { tab ->
            Card(
                id = tab.id,
                url = tab.url,
                title = tab.displayTitle(emptyTitle),
                favicon = tab.favicon,
                newTabPage = tab.url.isBlank() && !tab.openedByPage,
                isPrivate = tab.isPrivate,
            )
        }
        cards = new
        select(selectedId)
        if (!animate) {
            notifyDataSetChanged()
            return
        }
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = old.size
            override fun getNewListSize(): Int = new.size
            override fun areItemsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                old[oldPosition].id == new[newPosition].id
            override fun areContentsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                old[oldPosition] == new[newPosition]
        }).dispatchUpdatesTo(this)
    }

    /** Moves the mark of the selected tab. Leaves the cards themselves alone, so it is fine while scrolling. */
    fun select(tabId: String?) {
        if (tabId == selectedId) return
        selectedId = tabId
        attachedHolders.forEach { it.showSelection() }
    }

    fun tabIdAt(position: Int): String? = cards.getOrNull(position)?.id

    fun resizeCards(width: Int) {
        if (width == cardWidth) return
        cardWidth = width
        notifyDataSetChanged()
    }

    fun showNewTabPicture(picture: Bitmap?) {
        newTabPicture = picture
        cards.forEachIndexed { index, card -> if (card.newTabPage) notifyItemChanged(index) }
    }

    /** Only swaps the picture: pictures load while scrolling, and a new layout for each would make it stutter. */
    fun onThumbnailChanged(tabId: String) {
        boundHolders.forEach { if (it.tabId == tabId) it.showPicture() }
    }

    override fun getItemCount(): Int = cards.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardHolder =
        CardHolder(ItemTabCardBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: CardHolder, position: Int) {
        boundHolders.add(holder)
        holder.bind(cards[position])
    }

    override fun onViewRecycled(holder: CardHolder) {
        boundHolders.remove(holder)
    }

    /** A card coming back into view is not always bound again. */
    override fun onViewAttachedToWindow(holder: CardHolder) {
        attachedHolders.add(holder)
        holder.showSelection()
    }

    override fun onViewDetachedFromWindow(holder: CardHolder) {
        attachedHolders.remove(holder)
    }

    inner class CardHolder(
        private val binding: ItemTabCardBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        private var card: Card? = null
        val tabId: String? get() = card?.id

        init {
            // The layout attribute only works from Android 12.
            binding.root.clipToOutline = true
            binding.root.setOnClickListener { tabId?.let(onSelect) }
            binding.btnClose.setOnClickListener { tabId?.let(onClose) }
        }

        internal fun showSelection() {
            val selected = tabId != null && tabId == selectedId
            itemView.isActivated = selected
            binding.txtTitle.setTextColor(
                ContextCompat.getColor(
                    itemView.context,
                    if (selected) R.color.text_strong else R.color.text_primary,
                ),
            )
        }

        internal fun bind(card: Card) {
            this.card = card
            if (itemView.layoutParams.width != cardWidth) {
                itemView.updateLayoutParams { width = cardWidth }
            }
            showSelection()
            binding.txtTitle.text = card.title
            binding.imgFavicon.showTabFavicon(card.favicon, card.isPrivate, itemView.context.getColor(R.color.text_muted))
            showPicture()
        }

        internal fun showPicture() {
            val card = card ?: return
            val thumbnail = if (card.newTabPage) newTabPicture else thumbnailFor(card.id, card.url)
            binding.imgPage.setImageBitmap(thumbnail)
            binding.placeholder.visibility = if (thumbnail == null) View.VISIBLE else View.GONE
            if (thumbnail == null) {
                binding.imgPlaceholderFavicon.showTabFavicon(
                    card.favicon,
                    isPrivate = false,
                    globeColor = itemView.context.getColor(R.color.text_muted),
                )
                binding.txtPlaceholderHost.text = UrlResolver.extractHost(card.url)
            }
        }
    }
}
