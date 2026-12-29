package io.github.hooh24.tobira.settings

import android.graphics.Rect
import android.os.Bundle
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ActivityPieMenuSettingsBinding
import io.github.hooh24.tobira.databinding.ItemPieContextBinding
import io.github.hooh24.tobira.menu.PieContext
import io.github.hooh24.tobira.menu.PieMenuLayout
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.ui.IconLabelAdapter

/** Rearranges the pie menus (#121), one at a time. Every change is saved at once. */
class PieMenuSettingsActivity : SettingsBaseActivity() {
    private lateinit var binding: ActivityPieMenuSettingsBinding
    private lateinit var prefs: BrowserPrefs
    private lateinit var tabs: Map<PieContext, TextView>
    private lateinit var layout: PieMenuLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = BrowserPrefs(this)
        binding = ActivityPieMenuSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(
            binding.root,
            binding.header,
            R.string.settings_pie_menu,
            R.drawable.ic_refresh,
            R.string.cd_reset_menu_layout,
        ) { confirmReset() }

        tabs = PieContext.entries.associateWith { context ->
            ItemPieContextBinding.inflate(layoutInflater, binding.pieContexts, true).root.apply {
                setText(context.label)
                setOnClickListener { select(context) }
            }
        }
        binding.pieMenuEditor.onChanged = { prefs.setPieMenu(it.context, it.toSaved()) }
        binding.pieMenuEditor.onAddClick = { chooseItemToAdd() }

        val saved = savedInstanceState?.getString(STATE_CONTEXT)
        select(PieContext.entries.firstOrNull { it.id == saved } ?: PieContext.LINK)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_CONTEXT, layout.context.id)
    }

    private fun select(context: PieContext) {
        layout = PieMenuLayout(context, prefs.pieMenu(context))
        binding.pieMenuEditor.show(layout)
        for ((tabContext, tab) in tabs) {
            val selected = tabContext == context
            tab.isSelected = selected
            tab.setTextColor(getColor(if (selected) R.color.text_strong else R.color.text_secondary))
            if (selected) tab.post { tab.requestRectangleOnScreen(Rect(0, 0, tab.width, tab.height)) }
        }
    }

    private fun confirmReset() {
        val context = layout.context
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.menu_edit_reset_title)
            .setPositiveButton(R.string.action_ok) { _, _ ->
                prefs.resetPieMenu(context)
                select(context)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun chooseItemToAdd() {
        val items = layout.removed.toList()
        if (items.isEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.menu_edit_add_title)
            .setAdapter(IconLabelAdapter(this, items, { it.icon }, { it.label })) { _, which ->
                binding.pieMenuEditor.add(items[which])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private companion object {
        const val STATE_CONTEXT = "pie_context"
    }
}
