package io.github.hooh24.tobira.settings

import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.viewModels
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.checkbox.MaterialCheckBox
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.bookmarks.BookmarkHtml
import io.github.hooh24.tobira.bookmarks.BookmarkImport
import io.github.hooh24.tobira.bookmarks.BookmarkSelection
import io.github.hooh24.tobira.bookmarks.BookmarkSelection.Row
import io.github.hooh24.tobira.databinding.ActivityBookmarkImportBinding
import io.github.hooh24.tobira.databinding.ItemBookmarkFolderBinding
import io.github.hooh24.tobira.databinding.ItemBookmarkImportBinding
import io.github.hooh24.tobira.storage.BookmarkStore
import java.io.IOException
import kotlin.concurrent.thread

/** Choosing which bookmarks of the file in the intent's data are added (#89). None get pinned (#129). */
class BookmarkImportActivity : SettingsBaseActivity() {

    class Loaded(val source: BookmarkImport) {
        val selection = BookmarkSelection(source.folders)
    }

    /** Keeps the file's contents and the choice when the screen is rotated. */
    class Model(application: Application) : AndroidViewModel(application) {
        /** A failure when the file could not be read. */
        val loaded = MutableLiveData<Result<Loaded>>()
        private var started = false

        fun load(uri: Uri?) {
            if (started) return
            started = true
            val context = getApplication<Application>()
            thread(name = "tobira-bookmarks") {
                val result = runCatching {
                    val input = uri?.let { context.contentResolver.openInputStream(it) } ?: throw IOException("no stream")
                    val bookmarks = BookmarkHtml.parse(input.use { BookmarkHtml.read(it) })
                    val registered = BookmarkStore.forContext(context).getAll().mapTo(HashSet()) { it.url }
                    Loaded(BookmarkImport.of(bookmarks, registered, System.currentTimeMillis()))
                }.onFailure { Log.w(TAG, "import failed", it) }
                loaded.postValue(result)
            }
        }
    }

    private val model: Model by viewModels()
    private lateinit var binding: ActivityBookmarkImportBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBookmarkImportBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(binding.root, binding.header, R.string.bookmark_import_title)
        binding.txtImportMessage.setText(R.string.bookmark_import_reading)
        model.loaded.observe(this) { result ->
            result.onSuccess { show(it) }.onFailure {
                toast(getString(R.string.toast_bookmark_import_read_failed))
                finish()
            }
        }
        model.load(intent.data)
    }

    private fun show(loaded: Loaded) {
        val source = loaded.source
        val selection = loaded.selection
        val leftOut = source.duplicates + source.unsupported
        binding.txtImportLeftOut.isVisible = leftOut > 0
        binding.txtImportLeftOut.text =
            getString(R.string.bookmark_import_left_out, source.duplicates, source.unsupported)
        binding.txtImportMessage.isVisible = selection.total == 0
        binding.txtImportMessage.setText(R.string.bookmark_import_empty)
        binding.importContent.isVisible = selection.total > 0
        if (selection.total == 0) return

        val adapter = RowAdapter(selection) { renderCounts(selection) }
        binding.importRecycler.layoutManager = LinearLayoutManager(this)
        binding.importRecycler.adapter = adapter
        binding.rowSelectAll.setOnClickListener {
            selection.toggleAll()
            adapter.refreshChoice()
        }
        binding.btnImportAdd.setOnClickListener { add(selection) }
        renderCounts(selection)
    }

    private fun renderCounts(selection: BookmarkSelection) {
        val count = selection.count
        binding.checkSelectAll.checkedState = checkedState(count, selection.total)
        binding.txtSelectAllCount.text = getString(R.string.bookmark_import_count, count, selection.total)
        binding.btnImportAdd.text = getString(R.string.bookmark_import_add, count)
        binding.btnImportAdd.isEnabled = count > 0
    }

    /** The browser below shows them when it is resumed. */
    private fun add(selection: BookmarkSelection) {
        val store = BookmarkStore.forContext(this)
        val room = store.room
        if (selection.count > room) {
            toast(getString(R.string.toast_bookmark_import_too_many, BookmarkStore.MAX_ITEMS, room))
            return
        }
        runCatching { store.addAll(selection.items) }
            .onSuccess {
                toast(resources.getQuantityString(R.plurals.toast_bookmark_import_added, it, it))
                finish()
            }
            .onFailure {
                Log.w(TAG, "add failed", it)
                toast(getString(R.string.toast_bookmark_import_failed))
            }
    }

    private fun toast(text: String) = Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()

    /** Folders, each followed by its bookmarks while it is expanded. */
    private class RowAdapter(
        private val selection: BookmarkSelection,
        private val onChoiceChanged: () -> Unit,
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var rows = selection.rows()

        class FolderHolder(val binding: ItemBookmarkFolderBinding) : RecyclerView.ViewHolder(binding.root)
        class ItemHolder(val binding: ItemBookmarkImportBinding) : RecyclerView.ViewHolder(binding.root)

        /** With a payload the rows keep their views, so check marks and ripples run on. */
        fun refreshChoice() {
            notifyItemRangeChanged(0, rows.size, CHOICE)
            onChoiceChanged()
        }

        private fun toggleExpanded(folder: Int) {
            val at = rows.indexOf(Row.Folder(folder))
            val size = selection.folders[folder].items.size
            selection.toggleExpanded(folder)
            rows = selection.rows()
            notifyItemChanged(at, CHOICE)
            if (selection.isExpanded(folder)) notifyItemRangeInserted(at + 1, size) else notifyItemRangeRemoved(at + 1, size)
        }

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = if (rows[position] is Row.Folder) TYPE_FOLDER else TYPE_ITEM

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_FOLDER) {
                FolderHolder(ItemBookmarkFolderBinding.inflate(inflater, parent, false))
            } else {
                ItemHolder(ItemBookmarkImportBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Folder -> bindFolder((holder as FolderHolder).binding, row.index)
                is Row.Item -> bindItem((holder as ItemHolder).binding, row)
            }
        }

        private fun bindFolder(binding: ItemBookmarkFolderBinding, index: Int) {
            val context = binding.root.context
            val folder = selection.folders[index]
            val count = selection.countIn(index)
            val expanded = selection.isExpanded(index)
            val name = folder.path.joinToString(" / ").ifEmpty { context.getString(R.string.bookmark_import_no_folder) }
            binding.txtBookmarkFolder.text = name
            binding.txtBookmarkFolderCount.text =
                context.getString(R.string.bookmark_import_count, count, folder.items.size)
            binding.icBookmarkFolderExpand.setImageResource(
                if (expanded) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down,
            )
            binding.checkBookmarkFolder.checkedState = checkedState(count, folder.items.size)
            binding.checkBookmarkFolder.contentDescription =
                context.getString(R.string.cd_bookmark_import_select_folder, name)
            // It sets its own state on a tap, which refreshing then corrects.
            binding.checkBookmarkFolder.setOnClickListener {
                selection.toggleFolder(index)
                refreshChoice()
            }
            binding.root.setOnClickListener { toggleExpanded(index) }
        }

        private fun bindItem(binding: ItemBookmarkImportBinding, row: Row.Item) {
            binding.txtBookmarkTitle.text = row.item.title.ifBlank { row.item.url }
            binding.txtBookmarkUrl.text = row.item.url
            val chosen = selection.isChosen(row)
            binding.checkBookmark.isChecked = chosen
            ViewCompat.setStateDescription(binding.root, ViewCompat.getStateDescription(binding.checkBookmark))
            binding.root.setOnClickListener {
                selection.toggle(row)
                refreshChoice()
            }
        }
    }

    private companion object {
        const val TAG = "BookmarkImport"
        const val TYPE_FOLDER = 0
        const val TYPE_ITEM = 1
        val CHOICE = Any()

        fun checkedState(count: Int, total: Int): Int = when (count) {
            0 -> MaterialCheckBox.STATE_UNCHECKED
            total -> MaterialCheckBox.STATE_CHECKED
            else -> MaterialCheckBox.STATE_INDETERMINATE
        }
    }
}
