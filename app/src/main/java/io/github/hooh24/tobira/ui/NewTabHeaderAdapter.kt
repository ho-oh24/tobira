package io.github.hooh24.tobira.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import io.github.hooh24.tobira.databinding.ItemNewTabHeaderBinding

/** The logo and search box above the quick access tiles, as one row that scrolls with them. */
class NewTabHeaderAdapter(
    private val onClickSearchBox: () -> Unit,
    private val onClickBlank: () -> Unit,
) : RecyclerView.Adapter<NewTabHeaderAdapter.HeaderHolder>() {

    private var logo = true
    private var searchBox = true

    fun show(logo: Boolean, searchBox: Boolean) {
        if (logo == this.logo && searchBox == this.searchBox) return
        this.logo = logo
        this.searchBox = searchBox
        notifyItemChanged(0)
    }

    override fun getItemCount(): Int = 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HeaderHolder {
        val binding = ItemNewTabHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.newTabSearchBox.setOnClickListener { onClickSearchBox() }
        binding.root.setOnClickListener { onClickBlank() }
        return HeaderHolder(binding)
    }

    override fun onBindViewHolder(holder: HeaderHolder, position: Int) {
        holder.binding.newTabLogo.isVisible = logo
        holder.binding.newTabSearchBox.isVisible = searchBox
    }

    class HeaderHolder(val binding: ItemNewTabHeaderBinding) : RecyclerView.ViewHolder(binding.root)
}
