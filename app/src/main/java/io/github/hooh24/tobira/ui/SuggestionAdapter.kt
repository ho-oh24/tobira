package io.github.hooh24.tobira.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.UrlResolver
import io.github.hooh24.tobira.databinding.ItemSuggestionBinding
import io.github.hooh24.tobira.suggest.SuggestionRow
import io.github.hooh24.tobira.suggest.SuggestionSource

/**
 * Address bar suggestions. Position 0 is the best match; the list is laid out so that it sits
 * nearest the address bar, from the bottom up if that is below. New [SuggestionRow] kinds get their
 * own view type here.
 */
class SuggestionAdapter(
    private val onOpen: (SuggestionRow) -> Unit,
    private val onFill: (SuggestionRow) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    /** The address bar is above the list (#138). Rows submitted from then on point there. */
    var barAbove = false

    private var rows: List<SuggestionRow> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submit(newRows: List<SuggestionRow>) {
        rows = newRows.toList()
        notifyDataSetChanged()
    }

    override fun getItemId(position: Int): Long = rows[position].key.hashCode().toLong()

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is SuggestionRow.Page -> VIEW_TYPE_PAGE
        is SuggestionRow.EngineSearch -> VIEW_TYPE_ENGINE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val binding = ItemSuggestionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return when (viewType) {
            VIEW_TYPE_ENGINE -> EngineHolder(binding)
            else -> PageHolder(binding)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is SuggestionRow.Page -> (holder as PageHolder).bind(row)
            is SuggestionRow.EngineSearch -> (holder as EngineHolder).bind(row)
        }
    }

    override fun getItemCount(): Int = rows.size

    private inner class PageHolder(
        private val binding: ItemSuggestionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: SuggestionRow.Page) {
            val formattedUrl = UrlResolver.formatForAddressBar(row.url)
            binding.icSuggestionSource.setImageResource(
                when (row.source) {
                    SuggestionSource.QUICK_ACCESS -> R.drawable.ic_quick_access
                    SuggestionSource.BOOKMARK -> R.drawable.ic_star
                    SuggestionSource.EXTENSION -> row.icon
                    SuggestionSource.HISTORY -> R.drawable.ic_history
                },
            )
            binding.txtSuggestionTitle.text = row.title.ifBlank { formattedUrl }
            binding.txtSuggestionUrl.text = formattedUrl
            binding.root.setOnClickListener { onOpen(row) }
            binding.btnSuggestionFill.setOnClickListener { onFill(row) }
            // The arrow points down as it is.
            binding.btnSuggestionFill.scaleY = if (barAbove) -1f else 1f
        }
    }

    private inner class EngineHolder(
        private val binding: ItemSuggestionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        init {
            binding.icSuggestionSource.setImageResource(R.drawable.ic_search)
            // The input already holds the query; nothing to fill.
            binding.btnSuggestionFill.visibility = View.INVISIBLE
        }

        fun bind(row: SuggestionRow.EngineSearch) {
            binding.txtSuggestionTitle.text = row.query
            binding.txtSuggestionUrl.text =
                binding.root.context.getString(R.string.suggest_engine_search, row.engineName)
            binding.root.setOnClickListener { onOpen(row) }
        }
    }

    private companion object {
        const val VIEW_TYPE_PAGE = 1
        const val VIEW_TYPE_ENGINE = 2
    }
}
