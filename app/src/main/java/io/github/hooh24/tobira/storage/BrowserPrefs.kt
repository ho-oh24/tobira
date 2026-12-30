package io.github.hooh24.tobira.storage

import android.content.Context
import android.content.SharedPreferences
import io.github.hooh24.tobira.browser.PageOrientation
import io.github.hooh24.tobira.browser.TextZoom
import io.github.hooh24.tobira.menu.PieContext
import io.github.hooh24.tobira.menu.SavedPieMenu
import io.github.hooh24.tobira.theme.ColorTheme
import io.github.hooh24.tobira.theme.DisplayMode
import io.github.hooh24.tobira.ui.AddressBarPosition
import io.github.hooh24.tobira.ui.BarHeight
import io.github.hooh24.tobira.ui.TabBarPosition
import io.github.hooh24.tobira.ui.TabWidth

/** Every setting in [BrowserPrefs], for backup and restore (#95). */
data class PrefValues(
    val nightModeEnabled: Boolean,
    val textZoom: Int,
    val tabListAsCards: Boolean,
    val tabListButton: Boolean,
    val menuOrder: List<String>,
    val menuHidden: Set<String>,
    val adBlockEnabled: Boolean,
    val adBlockAllowedHosts: Set<String>,
    val searchFilterEnabled: Boolean,
    val homeLogo: Boolean,
    val homeSearchBox: Boolean,
    val homeQuickAccess: Boolean,
    val homeBackgroundDim: Int,
    val colorTheme: ColorTheme,
    val backgroundPlayback: Boolean,
    val tabBarPortrait: TabBarPosition,
    val tabBarLandscape: TabBarPosition,
    val addressBarPosition: AddressBarPosition,
    val hideBarsOnScroll: Boolean,
    val swipeInViewedOrder: Boolean,
    val pieMenus: Map<PieContext, SavedPieMenu>,
    val homeButton: Boolean,
    val tabWidth: Int,
    val confirmDownloads: Boolean,
    val displayMode: DisplayMode,
    val pieMenuEnabled: Boolean,
    val pullToRefresh: Boolean,
    val videoDoubleTapSkip: Boolean,
    val tabBarHeight: Int,
    val addressBarHeight: Int,
    val screenOrientation: PageOrientation,
    val rightEdgeForward: Boolean,
)

class BrowserPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("tobira_prefs", Context.MODE_PRIVATE)

    var nightModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_NIGHT_MODE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_NIGHT_MODE, value).apply()
        }

    /** ≡ menu item ids in display order (#6); empty = default order. */
    var menuOrder: List<String>
        get() = idList(KEY_MENU_ORDER)
        set(value) {
            prefs.edit().putString(KEY_MENU_ORDER, value.joinToString(",")).apply()
        }

    /** ≡ menu item ids the user hid. */
    var menuHidden: Set<String>
        get() = prefs.getStringSet(KEY_MENU_HIDDEN, null)?.toSet().orEmpty()
        set(value) {
            prefs.edit().putStringSet(KEY_MENU_HIDDEN, value.toSet()).apply()
        }

    /** Global ad-block switch (#7). */
    var adBlockEnabled: Boolean
        get() = prefs.getBoolean(KEY_AD_BLOCK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AD_BLOCK, value).apply()
        }

    /** Hosts where ad blocking is turned off from the ≡ menu. */
    var adBlockAllowedHosts: Set<String>
        get() = prefs.getStringSet(KEY_AD_BLOCK_ALLOWED, null)?.toSet().orEmpty()
        set(value) {
            prefs.edit().putStringSet(KEY_AD_BLOCK_ALLOWED, value.toSet()).apply()
        }

    /** Search result site exclusion (#70). */
    var searchFilterEnabled: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_FILTER, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SEARCH_FILTER, value).apply()
        }

    /** Tab list as a row of cards with page pictures (#103), or as the plain list. */
    var tabListAsCards: Boolean
        get() = prefs.getBoolean(KEY_TAB_LIST_CARDS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_TAB_LIST_CARDS, value).apply()
        }

    /** The tab list button in the address bar (#114); swiping on the tab bar works either way. */
    var tabListButton: Boolean
        get() = prefs.getBoolean(KEY_TAB_LIST_BUTTON, true)
        set(value) {
            prefs.edit().putBoolean(KEY_TAB_LIST_BUTTON, value).apply()
        }

    /** Text size of web pages in percent (#93); 100 = as the device sets it. */
    var textZoom: Int
        get() = TextZoom.coerce(prefs.getInt(KEY_TEXT_ZOOM, TextZoom.DEFAULT))
        set(value) {
            prefs.edit().putInt(KEY_TEXT_ZOOM, TextZoom.coerce(value)).apply()
        }

    /** Parts of the new tab page (#98). */
    var homeLogo: Boolean
        get() = prefs.getBoolean(KEY_HOME_LOGO, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HOME_LOGO, value).apply()
        }

    var homeSearchBox: Boolean
        get() = prefs.getBoolean(KEY_HOME_SEARCH_BOX, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HOME_SEARCH_BOX, value).apply()
        }

    var homeQuickAccess: Boolean
        get() = prefs.getBoolean(KEY_HOME_QUICK_ACCESS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HOME_QUICK_ACCESS, value).apply()
        }

    /** How much the new tab page's background picture is darkened, in percent (#98). */
    var homeBackgroundDim: Int
        get() = prefs.getInt(KEY_HOME_DIM, DEFAULT_HOME_DIM).coerceIn(0, MAX_HOME_DIM)
        set(value) {
            prefs.edit().putInt(KEY_HOME_DIM, value.coerceIn(0, MAX_HOME_DIM)).apply()
        }

    /** Colors of the bars and the accent (#106). */
    var colorTheme: ColorTheme
        get() = ColorTheme.fromId(prefs.getString(KEY_COLOR_THEME, null))
        set(value) {
            prefs.edit().putString(KEY_COLOR_THEME, value.id).apply()
        }

    /** Pages go on playing in the background, with controls in the notification (#132). */
    var backgroundPlayback: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND_PLAYBACK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BACKGROUND_PLAYBACK, value).apply()
        }

    /** Where the tab bar is while the screen is upright, and while it is sideways (#107). */
    var tabBarPortrait: TabBarPosition
        get() = TabBarPosition.fromId(prefs.getString(KEY_TAB_BAR_PORTRAIT, null))
        set(value) {
            prefs.edit().putString(KEY_TAB_BAR_PORTRAIT, value.id).apply()
        }

    var tabBarLandscape: TabBarPosition
        get() = TabBarPosition.fromId(prefs.getString(KEY_TAB_BAR_LANDSCAPE, null))
        set(value) {
            prefs.edit().putString(KEY_TAB_BAR_LANDSCAPE, value.id).apply()
        }

    /** Where the address bar is, however the screen is turned (#138). */
    var addressBarPosition: AddressBarPosition
        get() = AddressBarPosition.fromId(prefs.getString(KEY_ADDRESS_BAR, null))
        set(value) {
            prefs.edit().putString(KEY_ADDRESS_BAR, value.id).apply()
        }

    /** The address bar and the tab bar go away while a page is scrolled down (#138). */
    var hideBarsOnScroll: Boolean
        get() = prefs.getBoolean(KEY_HIDE_BARS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_HIDE_BARS, value).apply()
        }

    /** Swiping the address bar goes through the tabs in the order they were last looked at (#119). */
    var swipeInViewedOrder: Boolean
        get() = prefs.getBoolean(KEY_SWIPE_OPENED_ORDER, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SWIPE_OPENED_ORDER, value).apply()
        }

    /** The home button in the address bar (#150). */
    var homeButton: Boolean
        get() = prefs.getBoolean(KEY_HOME_BUTTON, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HOME_BUTTON, value).apply()
        }

    /** Width in dp of each tab in a tab bar above or below the page (#146). */
    var tabWidth: Int
        get() = TabWidth.coerce(prefs.getInt(KEY_TAB_WIDTH, TabWidth.DEFAULT))
        set(value) {
            prefs.edit().putInt(KEY_TAB_WIDTH, TabWidth.coerce(value)).apply()
        }

    /** Asks before a page's download starts (#145). */
    var confirmDownloads: Boolean
        get() = prefs.getBoolean(KEY_CONFIRM_DOWNLOADS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_CONFIRM_DOWNLOADS, value).apply()
        }

    /** Light or dark (#148). */
    var displayMode: DisplayMode
        get() = DisplayMode.fromId(prefs.getString(KEY_DISPLAY_MODE, null))
        set(value) {
            prefs.edit().putString(KEY_DISPLAY_MODE, value.id).apply()
        }

    /** Holding things opens a pie menu, or a list (#161). */
    var pieMenuEnabled: Boolean
        get() = prefs.getBoolean(KEY_PIE_MENU, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PIE_MENU, value).apply()
        }

    /** Pulling a page down past its top reloads it (#166). */
    var pullToRefresh: Boolean
        get() = prefs.getBoolean(KEY_PULL_TO_REFRESH, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PULL_TO_REFRESH, value).apply()
        }

    /** Double taps at the sides of a video skip in it (#165). */
    var videoDoubleTapSkip: Boolean
        get() = prefs.getBoolean(KEY_VIDEO_SKIP, true)
        set(value) {
            prefs.edit().putBoolean(KEY_VIDEO_SKIP, value).apply()
        }

    /** Height in dp of a tab bar above or below the page; one beside it gets wider or narrower (#162). */
    var tabBarHeight: Int
        get() = BarHeight.TAB_BAR.coerce(prefs.getInt(KEY_TAB_BAR_HEIGHT, BarHeight.TAB_BAR.default))
        set(value) {
            prefs.edit().putInt(KEY_TAB_BAR_HEIGHT, BarHeight.TAB_BAR.coerce(value)).apply()
        }

    /** Height in dp of the address bar (#162). */
    var addressBarHeight: Int
        get() = BarHeight.ADDRESS_BAR.coerce(prefs.getInt(KEY_ADDRESS_BAR_HEIGHT, BarHeight.ADDRESS_BAR.default))
        set(value) {
            prefs.edit().putInt(KEY_ADDRESS_BAR_HEIGHT, BarHeight.ADDRESS_BAR.coerce(value)).apply()
        }

    /** Which way up the browser is (#163). */
    var screenOrientation: PageOrientation
        get() = PageOrientation.fromId(prefs.getString(KEY_ORIENTATION, null))
        set(value) {
            prefs.edit().putString(KEY_ORIENTATION, value.id).apply()
        }

    /** The system's back gesture goes forward instead when it comes from the right edge (#172). */
    var rightEdgeForward: Boolean
        get() = prefs.getBoolean(KEY_RIGHT_EDGE_FORWARD, false)
        set(value) {
            prefs.edit().putBoolean(KEY_RIGHT_EDGE_FORWARD, value).apply()
        }

    /** What is in each pie menu, and in what order (#121). */
    fun pieMenu(context: PieContext) = SavedPieMenu(
        order = idList(pieOrderKey(context)),
        hidden = prefs.getStringSet(pieHiddenKey(context), null)?.toSet().orEmpty(),
    )

    fun setPieMenu(context: PieContext, menu: SavedPieMenu) {
        prefs.edit().putPieMenu(context, menu).apply()
    }

    fun resetPieMenu(context: PieContext) {
        prefs.edit().remove(pieOrderKey(context)).remove(pieHiddenKey(context)).apply()
    }

    private fun SharedPreferences.Editor.putPieMenu(context: PieContext, menu: SavedPieMenu) =
        putString(pieOrderKey(context), menu.order.joinToString(","))
            .putStringSet(pieHiddenKey(context), menu.hidden)

    private fun pieOrderKey(context: PieContext) = "pie_${context.id}_order"

    private fun pieHiddenKey(context: PieContext) = "pie_${context.id}_hidden"

    private fun idList(key: String): List<String> =
        prefs.getString(key, null)?.split(',')?.filter { it.isNotBlank() }.orEmpty()

    fun values() = PrefValues(
        nightModeEnabled = nightModeEnabled,
        textZoom = textZoom,
        tabListAsCards = tabListAsCards,
        tabListButton = tabListButton,
        menuOrder = menuOrder,
        menuHidden = menuHidden,
        adBlockEnabled = adBlockEnabled,
        adBlockAllowedHosts = adBlockAllowedHosts,
        searchFilterEnabled = searchFilterEnabled,
        homeLogo = homeLogo,
        homeSearchBox = homeSearchBox,
        homeQuickAccess = homeQuickAccess,
        homeBackgroundDim = homeBackgroundDim,
        colorTheme = colorTheme,
        backgroundPlayback = backgroundPlayback,
        tabBarPortrait = tabBarPortrait,
        tabBarLandscape = tabBarLandscape,
        addressBarPosition = addressBarPosition,
        hideBarsOnScroll = hideBarsOnScroll,
        swipeInViewedOrder = swipeInViewedOrder,
        pieMenus = PieContext.entries.associateWith { pieMenu(it) },
        homeButton = homeButton,
        tabWidth = tabWidth,
        confirmDownloads = confirmDownloads,
        displayMode = displayMode,
        pieMenuEnabled = pieMenuEnabled,
        pullToRefresh = pullToRefresh,
        videoDoubleTapSkip = videoDoubleTapSkip,
        tabBarHeight = tabBarHeight,
        addressBarHeight = addressBarHeight,
        screenOrientation = screenOrientation,
        rightEdgeForward = rightEdgeForward,
    )

    /** Writes all of [values] at once; false when they did not reach the disk. */
    fun replaceAll(values: PrefValues): Boolean = prefs.edit()
        .putBoolean(KEY_NIGHT_MODE, values.nightModeEnabled)
        .putInt(KEY_TEXT_ZOOM, values.textZoom)
        .putBoolean(KEY_TAB_LIST_CARDS, values.tabListAsCards)
        .putBoolean(KEY_TAB_LIST_BUTTON, values.tabListButton)
        .putString(KEY_MENU_ORDER, values.menuOrder.joinToString(","))
        .putStringSet(KEY_MENU_HIDDEN, values.menuHidden)
        .putBoolean(KEY_AD_BLOCK, values.adBlockEnabled)
        .putStringSet(KEY_AD_BLOCK_ALLOWED, values.adBlockAllowedHosts)
        .putBoolean(KEY_SEARCH_FILTER, values.searchFilterEnabled)
        .putBoolean(KEY_HOME_LOGO, values.homeLogo)
        .putBoolean(KEY_HOME_SEARCH_BOX, values.homeSearchBox)
        .putBoolean(KEY_HOME_QUICK_ACCESS, values.homeQuickAccess)
        .putInt(KEY_HOME_DIM, values.homeBackgroundDim)
        .putString(KEY_COLOR_THEME, values.colorTheme.id)
        .putBoolean(KEY_BACKGROUND_PLAYBACK, values.backgroundPlayback)
        .putString(KEY_TAB_BAR_PORTRAIT, values.tabBarPortrait.id)
        .putString(KEY_TAB_BAR_LANDSCAPE, values.tabBarLandscape.id)
        .putString(KEY_ADDRESS_BAR, values.addressBarPosition.id)
        .putBoolean(KEY_HIDE_BARS, values.hideBarsOnScroll)
        .putBoolean(KEY_SWIPE_OPENED_ORDER, values.swipeInViewedOrder)
        .putBoolean(KEY_HOME_BUTTON, values.homeButton)
        .putInt(KEY_TAB_WIDTH, values.tabWidth)
        .putBoolean(KEY_CONFIRM_DOWNLOADS, values.confirmDownloads)
        .putString(KEY_DISPLAY_MODE, values.displayMode.id)
        .putBoolean(KEY_PIE_MENU, values.pieMenuEnabled)
        .putBoolean(KEY_PULL_TO_REFRESH, values.pullToRefresh)
        .putBoolean(KEY_VIDEO_SKIP, values.videoDoubleTapSkip)
        .putInt(KEY_TAB_BAR_HEIGHT, values.tabBarHeight)
        .putInt(KEY_ADDRESS_BAR_HEIGHT, values.addressBarHeight)
        .putString(KEY_ORIENTATION, values.screenOrientation.id)
        .putBoolean(KEY_RIGHT_EDGE_FORWARD, values.rightEdgeForward)
        .apply { values.pieMenus.forEach { (context, menu) -> putPieMenu(context, menu) } }
        .commit()

    fun resetMenuLayout() {
        prefs.edit().remove(KEY_MENU_ORDER).remove(KEY_MENU_HIDDEN).apply()
    }

    companion object {
        const val MAX_HOME_DIM = 80
        private const val DEFAULT_HOME_DIM = 40

        private const val KEY_NIGHT_MODE = "night_mode_enabled"
        private const val KEY_MENU_ORDER = "menu_order"
        private const val KEY_MENU_HIDDEN = "menu_hidden"
        private const val KEY_AD_BLOCK = "ad_block_enabled"
        private const val KEY_AD_BLOCK_ALLOWED = "ad_block_allowed_hosts"
        private const val KEY_SEARCH_FILTER = "search_filter_enabled"
        private const val KEY_TAB_LIST_CARDS = "tab_list_cards"
        private const val KEY_TAB_LIST_BUTTON = "tab_list_button"
        private const val KEY_TEXT_ZOOM = "text_zoom"
        private const val KEY_HOME_LOGO = "home_logo"
        private const val KEY_HOME_SEARCH_BOX = "home_search_box"
        private const val KEY_HOME_QUICK_ACCESS = "home_quick_access"
        private const val KEY_HOME_DIM = "home_background_dim"
        private const val KEY_COLOR_THEME = "color_theme"
        private const val KEY_BACKGROUND_PLAYBACK = "background_playback"
        private const val KEY_TAB_BAR_PORTRAIT = "tab_bar_portrait"
        private const val KEY_TAB_BAR_LANDSCAPE = "tab_bar_landscape"
        private const val KEY_ADDRESS_BAR = "address_bar_position"
        private const val KEY_HIDE_BARS = "hide_bars_on_scroll"
        private const val KEY_SWIPE_OPENED_ORDER = "swipe_in_opened_order"
        private const val KEY_HOME_BUTTON = "home_button"
        private const val KEY_TAB_WIDTH = "tab_width"
        private const val KEY_CONFIRM_DOWNLOADS = "confirm_downloads"
        private const val KEY_DISPLAY_MODE = "display_mode"
        private const val KEY_PIE_MENU = "pie_menu_enabled"
        private const val KEY_PULL_TO_REFRESH = "pull_to_refresh"
        private const val KEY_VIDEO_SKIP = "video_double_tap_skip"
        private const val KEY_TAB_BAR_HEIGHT = "tab_bar_height"
        private const val KEY_ADDRESS_BAR_HEIGHT = "address_bar_height"
        private const val KEY_ORIENTATION = "screen_orientation"
        private const val KEY_RIGHT_EDGE_FORWARD = "right_edge_forward"
    }
}
