package io.github.hooh24.tobira.settings

import android.app.Activity
import android.content.Intent
import android.os.Build
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.extension.Extensions
import io.github.hooh24.tobira.i18n.AppLanguages
import io.github.hooh24.tobira.settings.SettingItem.Link
import io.github.hooh24.tobira.settings.SettingItem.Toggle
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.ui.BarHeight
import io.github.hooh24.tobira.ui.BrowserMenuSheet

/**
 * What is on the settings pages, and under which heading (#131). A new setting goes here; the
 * search on the top page then finds it too. Create it once the activity has its context.
 * [onChanged] is called after a dialog changed a value.
 */
class SettingsCatalog(private val activity: Activity, onChanged: () -> Unit) {
    private val prefs = BrowserPrefs(activity)
    private val dialogs = SettingsDialogs(activity, prefs, onChanged)

    /** The top page; the two flows need the activity that shows it. */
    fun top(backup: SettingsBackupFlow, bookmarkHtml: BookmarkHtmlFlow): List<SettingGroup> = listOf(
        SettingGroup(
            R.string.settings_group_display,
            listOf(
                Link(R.drawable.ic_night_mode, R.string.settings_display_mode, { text(prefs.displayMode.label) }) {
                    dialogs.showDisplayModeDialog()
                },
                Link(R.drawable.ic_palette, R.string.settings_color_theme, { text(prefs.colorTheme.label) }) {
                    dialogs.showColorThemeDialog()
                },
                page(R.drawable.ic_home, R.string.settings_home, HomeSettingsActivity::class.java),
                Link(
                    R.drawable.ic_globe,
                    R.string.settings_language,
                    { dialogs.languageName(AppLanguages.current(activity)) },
                ) { dialogs.showLanguageDialog() },
            ),
        ),
        SettingGroup(
            R.string.settings_group_controls,
            listOfNotNull(
                page(R.drawable.ic_address_bar, R.string.settings_bars, BarSettingsActivity::class.java),
                Link(R.drawable.ic_menu, R.string.menu_edit_title) { BrowserMenuSheet(activity, prefs).showEditor() },
                Toggle(
                    R.drawable.ic_pie_menu,
                    R.string.settings_use_pie_menu,
                    R.string.settings_use_pie_menu_note,
                    prefs::pieMenuEnabled,
                ),
                page(R.drawable.ic_pie_menu, R.string.settings_pie_menu, PieMenuSettingsActivity::class.java),
                Toggle(R.drawable.ic_refresh, R.string.settings_pull_to_refresh, null, prefs::pullToRefresh),
                // Older versions do not tell which edge the back gesture came from.
                Toggle(
                    R.drawable.ic_forward,
                    R.string.settings_right_edge_forward,
                    R.string.settings_right_edge_forward_note,
                    prefs::rightEdgeForward,
                ).takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE },
            ),
        ),
        SettingGroup(
            R.string.settings_group_search,
            listOf(
                page(R.drawable.ic_search, R.string.settings_search_engines, SearchEngineSettingsActivity::class.java),
                page(R.drawable.ic_visibility_off, R.string.settings_search_filter, SearchFilterSettingsActivity::class.java),
            ),
        ),
        SettingGroup(
            R.string.settings_group_sites,
            listOf(
                page(R.drawable.ic_shield, R.string.settings_ad_block, AdBlockSettingsActivity::class.java),
                page(R.drawable.ic_lock, R.string.settings_site_permissions, SitePermissionSettingsActivity::class.java),
                Toggle(
                    R.drawable.ic_media_play,
                    R.string.settings_background_playback,
                    R.string.settings_background_playback_note,
                    prefs::backgroundPlayback,
                ),
                Toggle(
                    R.drawable.ic_media_forward_10,
                    R.string.settings_video_skip,
                    R.string.settings_video_skip_note,
                    prefs::videoDoubleTapSkip,
                ),
                Toggle(R.drawable.ic_download, R.string.settings_confirm_downloads, null, prefs::confirmDownloads),
            ),
        ),
        SettingGroup(
            R.string.settings_group_data,
            listOf(
                Link(R.drawable.ic_backup, R.string.settings_backup) { backup.showChoices() },
                Link(R.drawable.ic_star_list, R.string.settings_bookmark_html) { bookmarkHtml.showChoices() },
                Link(R.drawable.ic_delete, R.string.settings_clear_browsing_data) { dialogs.showClearBrowsingDataDialog() },
            ),
        ),
        SettingGroup(
            R.string.settings_group_extensions,
            Extensions.installed.flatMap { it.settingsEntries }.map { entry ->
                Link(entry.icon, entry.label) { entry.onClick(activity) }
            },
        ),
    ).filter { it.items.isNotEmpty() }

    /** The page for the tab bar and the address bar; applied on return to the browser. */
    fun bars(): List<SettingGroup> = listOf(
        SettingGroup(
            R.string.settings_group_tab_bar,
            listOf(
                Link(
                    R.drawable.ic_tab_bar_portrait,
                    R.string.settings_tab_bar_portrait,
                    { text(prefs.tabBarPortrait.label) },
                ) { dialogs.showTabBarDialog(R.string.settings_tab_bar_portrait, prefs::tabBarPortrait) },
                Link(
                    R.drawable.ic_tab_bar_landscape,
                    R.string.settings_tab_bar_landscape,
                    { text(prefs.tabBarLandscape.label) },
                ) { dialogs.showTabBarDialog(R.string.settings_tab_bar_landscape, prefs::tabBarLandscape) },
                Link(R.drawable.ic_tab_width, R.string.settings_tab_width, { dialogs.tabWidthText(prefs.tabWidth) }) {
                    dialogs.showTabWidthDialog()
                },
                Link(
                    R.drawable.ic_bar_height,
                    R.string.settings_tab_bar_height,
                    { dialogs.barHeightText(prefs.tabBarHeight) },
                ) { dialogs.showBarHeightDialog(R.string.settings_tab_bar_height, BarHeight.TAB_BAR, prefs::tabBarHeight) },
            ),
        ),
        SettingGroup(
            R.string.settings_group_address_bar,
            listOf(
                Link(
                    R.drawable.ic_address_bar,
                    R.string.settings_address_bar_position,
                    { text(prefs.addressBarPosition.label) },
                ) { dialogs.showAddressBarDialog() },
                Link(
                    R.drawable.ic_bar_height,
                    R.string.settings_address_bar_height,
                    { dialogs.barHeightText(prefs.addressBarHeight) },
                ) {
                    dialogs.showBarHeightDialog(
                        R.string.settings_address_bar_height,
                        BarHeight.ADDRESS_BAR,
                        prefs::addressBarHeight,
                    )
                },
                Toggle(
                    R.drawable.ic_home,
                    R.string.settings_home_button,
                    R.string.settings_home_button_note,
                    prefs::homeButton,
                ),
                // The tab list also opens by swiping on the tab bar, so its button can go (#114).
                Toggle(
                    R.drawable.ic_view_cards,
                    R.string.settings_tab_list_button,
                    R.string.settings_tab_list_button_note,
                    prefs::tabListButton,
                ),
                Toggle(
                    R.drawable.ic_swap_horizontal,
                    R.string.settings_swipe_viewed_order,
                    R.string.settings_swipe_viewed_order_note,
                    prefs::swipeInViewedOrder,
                ),
            ),
        ),
        SettingGroup(
            R.string.settings_group_both_bars,
            listOf(
                Toggle(R.drawable.ic_fullscreen, R.string.settings_hide_bars_on_scroll, null, prefs::hideBarsOnScroll),
            ),
        ),
    )

    /** Which parts the new tab page shows (#98). */
    fun homeToggles(): List<SettingItem> = listOf(
        Toggle(R.drawable.ic_home, R.string.home_show_logo, null, prefs::homeLogo),
        Toggle(R.drawable.ic_search, R.string.home_show_search_box, null, prefs::homeSearchBox),
        Toggle(R.drawable.ic_quick_access, R.string.home_show_quick_access, null, prefs::homeQuickAccess),
    )

    /** What is one page further down, for the search; the picture is chosen on its own page. */
    fun nested(): List<SettingGroup> = bars() + SettingGroup(
        R.string.settings_home,
        listOf(page(R.drawable.ic_image, R.string.home_background, HomeSettingsActivity::class.java)) + homeToggles(),
    )

    private fun page(icon: Int, label: Int, target: Class<out Activity>) =
        Link(icon, label) { activity.startActivity(Intent(activity, target)) }

    private fun text(label: Int): String = activity.getString(label)
}
