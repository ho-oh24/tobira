package io.github.hooh24.tobira.settings

import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.core.view.isVisible
import io.github.hooh24.tobira.databinding.ItemSettingsEntryBinding
import io.github.hooh24.tobira.databinding.ItemSettingsHeadingBinding
import io.github.hooh24.tobira.databinding.ItemSettingsToggleBinding

/** Shows [SettingItem]s in [parent]. */
class SettingRows(private val parent: LinearLayout) {
    private val inflater = LayoutInflater.from(parent.context)
    private val refreshers = mutableListOf<() -> Unit>()

    fun show(groups: List<SettingGroup>) {
        clear()
        for (group in groups) {
            ItemSettingsHeadingBinding.inflate(inflater, parent, true).root.setText(group.label)
            group.items.forEach(::add)
        }
    }

    fun showItems(items: List<SettingItem>) {
        clear()
        items.forEach(::add)
    }

    /** Shows the values as they are now; they may have changed on another page. */
    fun refresh() = refreshers.forEach { it() }

    private fun clear() {
        parent.removeAllViews()
        refreshers.clear()
    }

    private fun add(item: SettingItem) = when (item) {
        is SettingItem.Link -> addLink(item)
        is SettingItem.Toggle -> addToggle(item)
    }

    private fun addLink(item: SettingItem.Link) {
        val row = ItemSettingsEntryBinding.inflate(inflater, parent, true)
        row.icSettingsEntry.setImageResource(item.icon)
        row.txtSettingsEntry.setText(item.label)
        row.root.setOnClickListener { item.onClick() }
        val value = item.value ?: return
        row.txtSettingsEntryValue.isVisible = true
        addRefresher { row.txtSettingsEntryValue.text = value() }
    }

    private fun addToggle(item: SettingItem.Toggle) {
        val row = ItemSettingsToggleBinding.inflate(inflater, parent, true)
        row.icSettingsToggle.setImageResource(item.icon)
        row.txtSettingsToggle.setText(item.label)
        row.txtSettingsToggleNote.isVisible = item.note != null
        item.note?.let { row.txtSettingsToggleNote.setText(it) }
        row.root.setOnClickListener {
            item.setting.set(!item.setting.get())
            row.switchSettings.isChecked = item.setting.get()
        }
        addRefresher { row.switchSettings.isChecked = item.setting.get() }
    }

    private fun addRefresher(refresh: () -> Unit) {
        refreshers += refresh
        refresh()
    }
}
