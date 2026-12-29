package io.github.hooh24.tobira.settings

import android.app.Activity
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isInvisible
import androidx.core.view.updateLayoutParams
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.BrowsingData
import io.github.hooh24.tobira.browser.BrowsingDataSelection
import io.github.hooh24.tobira.browser.WebViewDataEraser
import io.github.hooh24.tobira.browser.eraseBrowsingData
import io.github.hooh24.tobira.databinding.DialogBarHeightBinding
import io.github.hooh24.tobira.databinding.DialogTabWidthBinding
import io.github.hooh24.tobira.databinding.ItemColorThemeBinding
import io.github.hooh24.tobira.i18n.AppLanguage
import io.github.hooh24.tobira.i18n.AppLanguages
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.theme.ColorTheme
import io.github.hooh24.tobira.theme.ColorThemes
import io.github.hooh24.tobira.theme.DisplayMode
import io.github.hooh24.tobira.theme.DisplayModes
import io.github.hooh24.tobira.ui.AddressBarPosition
import io.github.hooh24.tobira.ui.BarHeight
import io.github.hooh24.tobira.ui.TabBarAdapter
import io.github.hooh24.tobira.ui.TabBarPosition
import io.github.hooh24.tobira.ui.TabWidth
import kotlin.reflect.KMutableProperty0

/** The settings that are chosen in a dialog; [onChanged] is called once one has a new value. */
class SettingsDialogs(
    private val activity: Activity,
    private val prefs: BrowserPrefs,
    private val onChanged: () -> Unit,
) {
    /** Where the tab bar goes in one orientation (#107); applied on return to the browser. */
    fun showTabBarDialog(@StringRes title: Int, setting: KMutableProperty0<TabBarPosition>) {
        showChoiceDialog(title, TabBarPosition.entries, { it.label }, setting)
    }

    /** Where the address bar goes (#138); applied on return to the browser too. */
    fun showAddressBarDialog() {
        showChoiceDialog(
            R.string.settings_address_bar_position,
            AddressBarPosition.entries,
            { it.label },
            prefs::addressBarPosition,
        )
    }

    private fun <T> showChoiceDialog(
        @StringRes title: Int,
        choices: List<T>,
        label: (T) -> Int,
        setting: KMutableProperty0<T>,
        afterChosen: () -> Unit = {},
    ) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setSingleChoiceItems(
                choices.map { activity.getString(label(it)) }.toTypedArray(),
                choices.indexOf(setting.get()),
            ) { dialog, which ->
                setting.set(choices[which])
                dialog.dismiss()
                onChanged()
                afterChosen()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    /** Light or dark (#148). */
    fun showDisplayModeDialog() {
        showChoiceDialog(
            R.string.settings_display_mode,
            DisplayMode.entries,
            { it.label },
            prefs::displayMode,
        ) { DisplayModes.apply(activity) }
    }

    /** How wide tabs are (#146), with one as it will look; applied on return to the browser. */
    fun showTabWidthDialog() {
        val binding = DialogTabWidthBinding.inflate(activity.layoutInflater)
        binding.tabWidthSample.txtTabTitle.setText(R.string.new_tab_title)
        binding.tabWidthSample.btnCloseTab.isClickable = false
        fun render(width: Int) {
            TabBarAdapter.fitToWidth(binding.tabWidthSample, width)
            binding.txtTabWidth.text = tabWidthText(width)
        }
        binding.sliderTabWidth.apply {
            valueFrom = TabWidth.MIN.toFloat()
            valueTo = TabWidth.MAX.toFloat()
            stepSize = TabWidth.STEP.toFloat()
            value = TabWidth.onStep(prefs.tabWidth).toFloat()
            addOnChangeListener { _, value, _ -> render(value.toInt()) }
        }
        render(prefs.tabWidth)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.settings_tab_width)
            .setView(binding.root)
            .setPositiveButton(R.string.action_save) { _, _ ->
                prefs.tabWidth = binding.sliderTabWidth.value.toInt()
                onChanged()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.tab_width_reset, null)
            .show()
        // Set here so that resetting leaves the dialog open.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            binding.sliderTabWidth.value = TabWidth.DEFAULT.toFloat()
        }
    }

    fun tabWidthText(width: Int): String =
        if (TabWidth.isIconOnly(width)) {
            activity.getString(R.string.tab_width_icon_only)
        } else {
            activity.getString(R.string.tab_width_dp, width)
        }

    /** How high a bar is (#162), with one that high; applied on return to the browser. */
    fun showBarHeightDialog(@StringRes title: Int, range: BarHeight, setting: KMutableProperty0<Int>) {
        val binding = DialogBarHeightBinding.inflate(activity.layoutInflater)
        val density = activity.resources.displayMetrics.density
        fun render(height: Int) {
            binding.txtBarHeight.text = barHeightText(height)
            binding.txtBarHeight.updateLayoutParams { this.height = (height * density).toInt() }
        }
        binding.sliderBarHeight.apply {
            contentDescription = activity.getString(title)
            valueFrom = range.min.toFloat()
            valueTo = range.max.toFloat()
            stepSize = BarHeight.STEP.toFloat()
            value = range.onStep(setting.get()).toFloat()
            addOnChangeListener { _, value, _ -> render(value.toInt()) }
        }
        render(setting.get())
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(binding.root)
            .setPositiveButton(R.string.action_save) { _, _ ->
                setting.set(binding.sliderBarHeight.value.toInt())
                onChanged()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.tab_width_reset, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            binding.sliderBarHeight.value = range.default.toFloat()
        }
    }

    fun barHeightText(height: Int): String = activity.getString(R.string.tab_width_dp, height)

    /** Each theme with a picture of a bar in its colors (#106). */
    fun showColorThemeDialog() {
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.settings_color_theme)
            .setView(ScrollView(activity).apply { addView(list) })
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        for (theme in ColorTheme.entries) {
            val themed = LayoutInflater.from(ContextThemeWrapper(activity, theme.style))
            val row = ItemColorThemeBinding.inflate(themed, list, true)
            val selected = theme == prefs.colorTheme
            row.txtColorTheme.setText(theme.label)
            row.icColorThemeSelected.isInvisible = !selected
            row.root.isSelected = selected
            row.root.setOnClickListener {
                prefs.colorTheme = theme
                dialog.dismiss()
                onChanged()
                ColorThemes.recreateIfChanged(activity)
            }
        }
        dialog.show()
    }

    /** The language of the app itself (#90). */
    fun showLanguageDialog() {
        val languages = AppLanguage.entries
        val names = languages.map { languageName(it) }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.settings_language)
            .setSingleChoiceItems(names, languages.indexOf(AppLanguages.current(activity))) { dialog, which ->
                dialog.dismiss()
                AppLanguages.choose(activity, languages[which])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    fun languageName(language: AppLanguage): String =
        language.nativeName ?: activity.getString(R.string.language_system)

    /** Clears cookies, cache and site data (#87); nothing is checked at first. */
    fun showClearBrowsingDataDialog() {
        val selection = BrowsingDataSelection()
        val labels = BrowsingData.entries.map { activity.getString(it.label) }.toTypedArray()
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.settings_clear_browsing_data)
            .setMultiChoiceItems(labels, null) { shown, which, isChecked ->
                selection.set(BrowsingData.entries[which], isChecked)
                (shown as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = selection.canErase
            }
            .setPositiveButton(R.string.action_delete) { _, _ -> clearBrowsingData(selection.selected) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = selection.canErase
    }

    private fun clearBrowsingData(targets: Set<BrowsingData>) {
        // Cookies finish asynchronously, possibly after this screen is closed.
        val appContext = activity.applicationContext
        eraseBrowsingData(targets, WebViewDataEraser(activity)) {
            Toast.makeText(appContext, R.string.toast_browsing_data_cleared, Toast.LENGTH_SHORT).show()
        }
    }
}
