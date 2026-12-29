package io.github.hooh24.tobira.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.UrlResolver
import io.github.hooh24.tobira.databinding.ItemHistoryBinding
import io.github.hooh24.tobira.databinding.SheetHistoryBinding
import io.github.hooh24.tobira.model.HistoryEntry

class HistoryListSheet(
    private val context: Context,
    private val historyProvider: () -> List<HistoryEntry>,
    private val onOpenHistory: (HistoryEntry) -> Unit,
    private val onDeleteHistory: (HistoryEntry) -> Unit,
    private val onClearHistory: () -> Unit,
) {
    private var dialog: BottomSheetDialog? = null
    private var binding: SheetHistoryBinding? = null
    private var adapter: HistoryAdapter? = null

    fun show() {
        dismiss()
        val sheetDialog = BottomSheetDialog(context)
        val sheetBinding = SheetHistoryBinding.inflate(LayoutInflater.from(context))
        val listAdapter = HistoryAdapter(
            dateFormat = ShortDateTime(context),
            onOpen = { entry ->
                sheetDialog.dismiss()
                onOpenHistory(entry)
            },
            onDelete = { entry ->
                onDeleteHistory(entry)
                refresh()
            },
        )

        sheetBinding.historyRecycler.layoutManager = LinearLayoutManager(context)
        sheetBinding.historyRecycler.adapter = listAdapter
        sheetBinding.btnClearHistory.setOnClickListener {
            if (historyProvider().isEmpty()) return@setOnClickListener
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.history_clear_title)
                .setPositiveButton(R.string.action_delete) { _, _ ->
                    onClearHistory()
                    refresh()
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }

        sheetDialog.setContentView(sheetBinding.root)
        sheetDialog.setOnDismissListener {
            dialog = null
            binding = null
            adapter = null
        }

        dialog = sheetDialog
        binding = sheetBinding
        adapter = listAdapter
        refresh()
        sheetDialog.show()
    }

    private fun refresh() {
        val currentBinding = binding ?: return
        val currentAdapter = adapter ?: return
        val items = historyProvider()
        val empty = items.isEmpty()
        currentBinding.txtEmptyHistory.visibility = if (empty) View.VISIBLE else View.GONE
        currentBinding.historyRecycler.visibility = if (empty) View.GONE else View.VISIBLE
        currentBinding.btnClearHistory.visibility = if (empty) View.INVISIBLE else View.VISIBLE
        currentAdapter.submit(items)
    }

    fun isShowing(): Boolean = dialog?.isShowing == true

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
        binding = null
        adapter = null
    }

    private class HistoryAdapter(
        private val dateFormat: ShortDateTime,
        private val onOpen: (HistoryEntry) -> Unit,
        private val onDelete: (HistoryEntry) -> Unit,
    ) : RecyclerView.Adapter<HistoryAdapter.RowHolder>() {

        private var items: List<HistoryEntry> = emptyList()

        fun submit(newItems: List<HistoryEntry>) {
            items = newItems.toList()
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
            val binding = ItemHistoryBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
            return RowHolder(binding)
        }

        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class RowHolder(
            private val binding: ItemHistoryBinding,
        ) : RecyclerView.ViewHolder(binding.root) {
            fun bind(item: HistoryEntry) {
                binding.txtHistoryTitle.text = item.title
                binding.txtHistoryUrl.text = UrlResolver.formatForAddressBar(item.url)
                binding.txtHistoryTime.text = if (item.visitedAt > 0L) {
                    dateFormat.format(item.visitedAt)
                } else {
                    ""
                }
                binding.root.setOnClickListener { onOpen(item) }
                binding.btnDeleteHistory.setOnClickListener { onDelete(item) }
            }
        }
    }
}
