package io.github.hooh24.tobira.backup

import io.github.hooh24.tobira.browser.PageOrientation
import io.github.hooh24.tobira.menu.PieContext
import io.github.hooh24.tobira.menu.SavedPieMenu
import io.github.hooh24.tobira.model.BookmarkItem
import io.github.hooh24.tobira.search.SearchConfig
import io.github.hooh24.tobira.theme.ColorTheme
import io.github.hooh24.tobira.theme.DisplayMode
import io.github.hooh24.tobira.ui.AddressBarPosition
import io.github.hooh24.tobira.ui.TabBarPosition

/** A subscribed filter list as a backup keeps it; its rules are downloaded again. */
data class ListEntry(val url: String, val title: String, val enabled: Boolean)

/**
 * The settings a backup file holds (#95). This is the whole allow list: what has no field here is
 * never written. A null field was not in the file, and restoring leaves that setting alone.
 */
data class SettingsBackup(
    val nightMode: Boolean? = null,
    val textZoom: Int? = null,
    val tabListAsCards: Boolean? = null,
    val tabListButton: Boolean? = null,
    val menuOrder: List<String>? = null,
    val menuHidden: Set<String>? = null,
    val adBlockEnabled: Boolean? = null,
    val trackerBlockEnabled: Boolean? = null,
    val adBlockAllowedHosts: Set<String>? = null,
    val adBlockLists: List<ListEntry>? = null,
    val searchFilterEnabled: Boolean? = null,
    val searchFilterLists: List<ListEntry>? = null,
    /** Without the logos chosen for the engines (#152). */
    val searchConfig: SearchConfig? = null,
    /** The pinned bookmarks, without their icons: pictures are not in the file (#98). */
    val quickAccess: List<BookmarkItem>? = null,
    /** The other bookmarks (#129), apart so that older apps still read [quickAccess]. */
    val bookmarks: List<BookmarkItem>? = null,
    val homeLogo: Boolean? = null,
    val homeSearchBox: Boolean? = null,
    val homeQuickAccess: Boolean? = null,
    val homeBackgroundDim: Int? = null,
    /** The exception (#106): restoring a file without it goes back to the default colors. */
    val colorTheme: ColorTheme? = null,
    val backgroundPlayback: Boolean? = null,
    val tabBarPortrait: TabBarPosition? = null,
    val tabBarLandscape: TabBarPosition? = null,
    val addressBarPosition: AddressBarPosition? = null,
    val hideBarsOnScroll: Boolean? = null,
    val swipeInViewedOrder: Boolean? = null,
    /** A pie menu that is not in here is left alone too (#121). */
    val pieMenus: Map<PieContext, SavedPieMenu>? = null,
    val homeButton: Boolean? = null,
    val tabWidth: Int? = null,
    val confirmDownloads: Boolean? = null,
    val displayMode: DisplayMode? = null,
    val pieMenuEnabled: Boolean? = null,
    val pullToRefresh: Boolean? = null,
    val rightEdgeForward: Boolean? = null,
    val videoDoubleTapSkip: Boolean? = null,
    val tabBarHeight: Int? = null,
    val addressBarHeight: Int? = null,
    val screenOrientation: PageOrientation? = null,
)

/** Why a file cannot be restored. */
sealed class BackupException(message: String) : Exception(message) {
    class Broken(message: String) : BackupException(message)
    class TooNew(val version: Int) : BackupException("version $version")
}
