package io.github.hooh24.tobira.settings

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ActivitySettingsBinding

/** Settings top page: the rows of [SettingsCatalog.top], and a search through all pages (#131). */
class SettingsActivity : SettingsBaseActivity() {
    private lateinit var binding: ActivitySettingsBinding
    private lateinit var rows: SettingRows
    private lateinit var topGroups: List<SettingGroup>
    private lateinit var allGroups: List<SettingGroup>
    private var shownWords = emptyList<String>()

    // Registered here, as they wait for the file picker's results.
    private val backupFlow = SettingsBackupFlow(this, onRestored = { rows.refresh() })
    private val bookmarkHtmlFlow = BookmarkHtmlFlow(this)

    /** "Back" leaves the search first. */
    private val leaveSearch = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = binding.inputSettingsSearch.text.clear()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(binding.root, binding.header, R.string.settings_title)

        rows = SettingRows(binding.settingsEntries)
        val catalog = SettingsCatalog(this) { rows.refresh() }
        topGroups = catalog.top(backupFlow, bookmarkHtmlFlow)
        allGroups = topGroups + catalog.nested()
        rows.show(topGroups)

        onBackPressedDispatcher.addCallback(this, leaveSearch)
        // Also called when the text comes back after the activity was recreated.
        binding.inputSettingsSearch.doAfterTextChanged { search(it?.toString().orEmpty()) }
    }

    override fun onStart() {
        super.onStart()
        rows.refresh()
    }

    private fun search(query: String) {
        leaveSearch.isEnabled = query.isNotEmpty()
        val words = SettingsSearch.words(query)
        if (words == shownWords) return
        shownWords = words
        val found = if (words.isEmpty()) topGroups else find(words)
        rows.show(found)
        binding.txtSettingsEmpty.isVisible = found.isEmpty()
        binding.settingsScroll.scrollTo(0, 0)
    }

    private fun find(words: List<String>): List<SettingGroup> = allGroups.mapNotNull { group ->
        val items = group.items.filter { item ->
            val note = (item as? SettingItem.Toggle)?.note
            SettingsSearch.matches(words, listOfNotNull(group.label, item.label, note).map { getString(it) })
        }
        if (items.isEmpty()) null else SettingGroup(group.label, items)
    }
}
