package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.bookmarks.BookmarkSearch
import io.github.hooh24.tobira.browser.UrlResolver
import io.github.hooh24.tobira.databinding.ItemBookmarkRowBinding
import io.github.hooh24.tobira.databinding.SheetBookmarkListBinding
import io.github.hooh24.tobira.model.BookmarkItem
import io.github.hooh24.tobira.theme.themeColor
import java.text.DateFormat
import java.util.Date

/** The bookmarks, latest first, with a search field (#129). */
class BookmarkListSheet(
    private val context: Context,
    private val bookmarks: () -> List<BookmarkItem>,
    private val onOpen: (BookmarkItem) -> Unit,
    private val onTogglePin: (BookmarkItem) -> Unit,
    private val onShowActions: (BookmarkItem) -> Unit,
) {
    private var dialog: BottomSheetDialog? = null
    private var binding: SheetBookmarkListBinding? = null
    private var adapter: RowAdapter? = null
    private var search = BookmarkSearch(emptyList())

    fun show() {
        dismiss()
        val sheetDialog = BottomSheetDialog(context)
        val sheetBinding = SheetBookmarkListBinding.inflate(LayoutInflater.from(context))
        val listAdapter = RowAdapter { item ->
            sheetDialog.dismiss()
            onOpen(item)
        }
        sheetBinding.bookmarkListRecycler.layoutManager = LinearLayoutManager(context)
        sheetBinding.bookmarkListRecycler.adapter = listAdapter
        sheetBinding.inputBookmarkSearch.doAfterTextChanged {
            showMatches()
            sheetBinding.bookmarkListRecycler.scrollToPosition(0)
        }

        sheetDialog.setContentView(sheetBinding.root)
        keepHeight(sheetDialog, sheetBinding)
        sheetDialog.setOnDismissListener {
            if (dialog === sheetDialog) forget()
        }

        dialog = sheetDialog
        binding = sheetBinding
        adapter = listAdapter
        refresh()
        sheetDialog.show()
    }

    /** The sheet must not shrink with the matches, nor the keyboard cover the last ones. */
    private fun keepHeight(sheetDialog: BottomSheetDialog, sheetBinding: SheetBookmarkListBinding) {
        val sheet = sheetBinding.root.parent as View
        sheet.updateLayoutParams { height = ViewGroup.LayoutParams.MATCH_PARENT }
        sheetDialog.behavior.maxHeight =
            (context.resources.displayMetrics.heightPixels * MAX_HEIGHT_FRACTION).toInt()
        sheetDialog.behavior.skipCollapsed = true
        sheetDialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        @Suppress("DEPRECATION")
        sheetDialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        ViewCompat.setOnApplyWindowInsetsListener(sheetBinding.bookmarkListRecycler) { list, insets ->
            val covered = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            // The sheet has padding of its own for some of it, set before its contents get here.
            list.updatePadding(bottom = (covered.bottom - sheet.paddingBottom).coerceAtLeast(0))
            insets
        }
    }

    /** Call when the bookmarks have changed. */
    fun refresh() {
        if (binding == null) return
        search = BookmarkSearch(bookmarks())
        showMatches()
    }

    private fun showMatches() {
        val currentBinding = binding ?: return
        val query = currentBinding.inputBookmarkSearch.text?.toString().orEmpty()
        val matches = search.find(query)
        currentBinding.txtBookmarkListEmpty.isVisible = matches.isEmpty()
        currentBinding.txtBookmarkListEmpty.setText(
            if (query.isBlank()) R.string.bookmark_list_empty else R.string.bookmark_list_no_match,
        )
        adapter?.submit(matches)
    }

    fun isShowing(): Boolean = dialog?.isShowing == true

    fun dismiss() {
        dialog?.dismiss()
        forget()
    }

    private fun forget() {
        dialog = null
        binding = null
        adapter = null
        search = BookmarkSearch(emptyList())
    }

    private inner class RowAdapter(
        private val onOpenRow: (BookmarkItem) -> Unit,
    ) : RecyclerView.Adapter<RowHolder>() {

        private var items: List<BookmarkItem> = emptyList()

        /** With the year: bookmarks are kept for long. */
        private val dateFormat =
            DateFormat.getDateInstance(DateFormat.MEDIUM, context.resources.configuration.locales[0])

        @SuppressLint("NotifyDataSetChanged")
        fun submit(newItems: List<BookmarkItem>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            RowHolder(ItemBookmarkRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            val item = items[position]
            val row = holder.binding
            val url = UrlResolver.formatForAddressBar(item.url)
            row.txtBookmarkRowTitle.text = item.title.ifBlank { url }
            row.txtBookmarkRowUrl.text = url
            row.txtBookmarkRowTime.text = if (item.createdAt > 0L) dateFormat.format(Date(item.createdAt)) else ""
            row.btnBookmarkRowPin.setColorFilter(
                if (item.pinned) context.themeColor(R.attr.themeAccent) else context.getColor(R.color.text_muted),
            )
            row.btnBookmarkRowPin.contentDescription = context.getString(
                if (item.pinned) R.string.bookmark_unpin else R.string.bookmark_pin,
            )
            row.btnBookmarkRowPin.setOnClickListener { onTogglePin(item) }
            row.btnBookmarkRowMore.setOnClickListener { onShowActions(item) }
            row.root.setOnClickListener { onOpenRow(item) }
            row.root.setOnLongClickListener {
                onShowActions(item)
                true
            }
        }
    }

    private class RowHolder(val binding: ItemBookmarkRowBinding) : RecyclerView.ViewHolder(binding.root)

    private companion object {
        const val MAX_HEIGHT_FRACTION = 0.9f
    }
}
