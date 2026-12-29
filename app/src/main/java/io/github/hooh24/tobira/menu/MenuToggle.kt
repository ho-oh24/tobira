package io.github.hooh24.tobira.menu

import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.storage.BrowserPrefs
import kotlin.reflect.KMutableProperty1

/**
 * Switches of the settings screen that can be put into the ≡ menu (#163). They are not in it until
 * the user adds them.
 */
enum class MenuToggle(
    override val id: String,
    override val icon: Int,
    /** Short, for the tile. */
    override val label: Int,
    /** As in the settings. */
    override val contentDescription: Int,
    val setting: KMutableProperty1<BrowserPrefs, Boolean>,
) : MenuItem {
    BACKGROUND_PLAYBACK(
        "toggle_background_playback", R.drawable.ic_media_play,
        R.string.menu_toggle_background_playback, R.string.settings_background_playback, BrowserPrefs::backgroundPlayback,
    ),
    VIDEO_SKIP(
        "toggle_video_skip", R.drawable.ic_media_forward_10,
        R.string.menu_toggle_video_skip, R.string.settings_video_skip, BrowserPrefs::videoDoubleTapSkip,
    ),
    PULL_TO_REFRESH(
        "toggle_pull_to_refresh", R.drawable.ic_refresh,
        R.string.menu_toggle_pull_to_refresh, R.string.settings_pull_to_refresh, BrowserPrefs::pullToRefresh,
    ),
    HIDE_BARS(
        "toggle_hide_bars", R.drawable.ic_fullscreen,
        R.string.menu_toggle_hide_bars, R.string.settings_hide_bars_on_scroll, BrowserPrefs::hideBarsOnScroll,
    ),
    PIE_MENU(
        "toggle_pie_menu", R.drawable.ic_pie_menu,
        R.string.menu_toggle_pie_menu, R.string.settings_use_pie_menu, BrowserPrefs::pieMenuEnabled,
    ),
    ;

    override val hideable: Boolean get() = true
    override val initiallyHidden: Boolean get() = true
}
