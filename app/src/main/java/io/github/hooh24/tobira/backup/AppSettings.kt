package io.github.hooh24.tobira.backup

import android.content.Context
import io.github.hooh24.tobira.adblock.AdBlocker
import io.github.hooh24.tobira.adblock.FilterLists
import io.github.hooh24.tobira.adblock.FilterSubscription
import io.github.hooh24.tobira.model.BookmarkItem
import io.github.hooh24.tobira.search.SearchConfig
import io.github.hooh24.tobira.search.SearchEngine
import io.github.hooh24.tobira.searchfilter.SearchResultFilter
import io.github.hooh24.tobira.storage.BookmarkStore
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.storage.PrefValues
import io.github.hooh24.tobira.storage.SearchEngineStore
import io.github.hooh24.tobira.theme.ColorTheme
import io.github.hooh24.tobira.theme.DisplayModes
import java.io.IOException

/**
 * Collects the settings to back up and puts restored ones in place (#95). Main thread only.
 *
 * Left out on purpose: history, open and closed tabs, page pictures, cookies, downloaded rules and
 * icons, pictures chosen for the new tab page and the search engines, the app's
 * language, which belongs to the device's own settings (#90), and everything extensions keep, which includes sign-in data.
 */
class AppSettings(private val context: Context) : SettingsTarget<AppSettings.State> {

    data class State(
        val prefs: PrefValues,
        val adLists: List<FilterSubscription>,
        val searchLists: List<SearchResultFilter.Subscription>,
        val searchConfig: SearchConfig,
        val bookmarks: List<BookmarkItem>,
    )

    override fun read() = State(
        prefs = BrowserPrefs(context).values(),
        adLists = AdBlocker.get(context).subscriptions,
        searchLists = SearchResultFilter.get(context).subscriptions,
        searchConfig = SearchEngineStore.forContext(context).load(),
        bookmarks = BookmarkStore.forContext(context).getAll(),
    )

    override fun merge(current: State, backup: SettingsBackup): State = merged(current, backup)

    override fun write(state: State) {
        val adBlocker = AdBlocker.get(context)
        val searchFilter = SearchResultFilter.get(context)
        SearchEngineStore.forContext(context).save(state.searchConfig)
        BookmarkStore.forContext(context).replaceAll(state.bookmarks)
        adBlocker.replaceSubscriptions(state.adLists)
        searchFilter.replaceSubscriptions(state.searchLists)
        if (!BrowserPrefs(context).replaceAll(state.prefs)) throw IOException("prefs not saved")
        DisplayModes.apply(context)
        adBlocker.onSettingsRestored()
        searchFilter.onSettingsRestored()
    }

    companion object {
        fun toBackup(state: State) = SettingsBackup(
            nightMode = state.prefs.nightModeEnabled,
            textZoom = state.prefs.textZoom,
            tabListAsCards = state.prefs.tabListAsCards,
            tabListButton = state.prefs.tabListButton,
            menuOrder = state.prefs.menuOrder,
            menuHidden = state.prefs.menuHidden,
            adBlockEnabled = state.prefs.adBlockEnabled,
            trackerBlockEnabled = state.adLists.any { it.tracker && it.enabled },
            adBlockAllowedHosts = state.prefs.adBlockAllowedHosts,
            adBlockLists = FilterLists.toBackup(state.adLists),
            searchFilterEnabled = state.prefs.searchFilterEnabled,
            searchFilterLists = state.searchLists.map { ListEntry(it.url, it.title, it.enabled) },
            searchConfig = state.searchConfig.withIcons { null },
            quickAccess = state.bookmarks.filter { it.pinned }.map { it.copy(icon = null) },
            bookmarks = state.bookmarks.filterNot { it.pinned }.map { it.copy(icon = null) },
            homeLogo = state.prefs.homeLogo,
            homeSearchBox = state.prefs.homeSearchBox,
            homeQuickAccess = state.prefs.homeQuickAccess,
            homeBackgroundDim = state.prefs.homeBackgroundDim,
            colorTheme = state.prefs.colorTheme,
            backgroundPlayback = state.prefs.backgroundPlayback,
            tabBarPortrait = state.prefs.tabBarPortrait,
            tabBarLandscape = state.prefs.tabBarLandscape,
            addressBarPosition = state.prefs.addressBarPosition,
            hideBarsOnScroll = state.prefs.hideBarsOnScroll,
            swipeInViewedOrder = state.prefs.swipeInViewedOrder,
            pieMenus = state.prefs.pieMenus,
            homeButton = state.prefs.homeButton,
            tabWidth = state.prefs.tabWidth,
            confirmDownloads = state.prefs.confirmDownloads,
            displayMode = state.prefs.displayMode,
            pieMenuEnabled = state.prefs.pieMenuEnabled,
            pullToRefresh = state.prefs.pullToRefresh,
            videoDoubleTapSkip = state.prefs.videoDoubleTapSkip,
            tabBarHeight = state.prefs.tabBarHeight,
            addressBarHeight = state.prefs.addressBarHeight,
            screenOrientation = state.prefs.screenOrientation,
            rightEdgeForward = state.prefs.rightEdgeForward,
        )

        fun merged(current: State, backup: SettingsBackup) = State(
            prefs = PrefValues(
                nightModeEnabled = backup.nightMode ?: current.prefs.nightModeEnabled,
                textZoom = backup.textZoom ?: current.prefs.textZoom,
                tabListAsCards = backup.tabListAsCards ?: current.prefs.tabListAsCards,
                tabListButton = backup.tabListButton ?: current.prefs.tabListButton,
                menuOrder = backup.menuOrder ?: current.prefs.menuOrder,
                menuHidden = backup.menuHidden ?: current.prefs.menuHidden,
                adBlockEnabled = backup.adBlockEnabled ?: current.prefs.adBlockEnabled,
                adBlockAllowedHosts = backup.adBlockAllowedHosts ?: current.prefs.adBlockAllowedHosts,
                searchFilterEnabled = backup.searchFilterEnabled ?: current.prefs.searchFilterEnabled,
                homeLogo = backup.homeLogo ?: current.prefs.homeLogo,
                homeSearchBox = backup.homeSearchBox ?: current.prefs.homeSearchBox,
                homeQuickAccess = backup.homeQuickAccess ?: current.prefs.homeQuickAccess,
                homeBackgroundDim = backup.homeBackgroundDim ?: current.prefs.homeBackgroundDim,
                colorTheme = backup.colorTheme ?: ColorTheme.DEFAULT,
                backgroundPlayback = backup.backgroundPlayback ?: current.prefs.backgroundPlayback,
                tabBarPortrait = backup.tabBarPortrait ?: current.prefs.tabBarPortrait,
                tabBarLandscape = backup.tabBarLandscape ?: current.prefs.tabBarLandscape,
                addressBarPosition = backup.addressBarPosition ?: current.prefs.addressBarPosition,
                hideBarsOnScroll = backup.hideBarsOnScroll ?: current.prefs.hideBarsOnScroll,
                swipeInViewedOrder = backup.swipeInViewedOrder ?: current.prefs.swipeInViewedOrder,
                pieMenus = current.prefs.pieMenus + backup.pieMenus.orEmpty(),
                homeButton = backup.homeButton ?: current.prefs.homeButton,
                tabWidth = backup.tabWidth ?: current.prefs.tabWidth,
                confirmDownloads = backup.confirmDownloads ?: current.prefs.confirmDownloads,
                displayMode = backup.displayMode ?: current.prefs.displayMode,
                pieMenuEnabled = backup.pieMenuEnabled ?: current.prefs.pieMenuEnabled,
                pullToRefresh = backup.pullToRefresh ?: current.prefs.pullToRefresh,
                videoDoubleTapSkip = backup.videoDoubleTapSkip ?: current.prefs.videoDoubleTapSkip,
                tabBarHeight = backup.tabBarHeight ?: current.prefs.tabBarHeight,
                addressBarHeight = backup.addressBarHeight ?: current.prefs.addressBarHeight,
                screenOrientation = backup.screenOrientation ?: current.prefs.screenOrientation,
                rightEdgeForward = backup.rightEdgeForward ?: current.prefs.rightEdgeForward,
            ),
            adLists = FilterLists.fromBackup(current.adLists, backup.adBlockLists, backup.trackerBlockEnabled),
            searchLists = backup.searchFilterLists
                ?.let { SearchResultFilter.fromBackup(current.searchLists, it) }
                ?: current.searchLists,
            searchConfig = backup.searchConfig?.withIcons { engine ->
                current.searchConfig.engines.firstOrNull { it.id == engine.id }?.icon
            } ?: current.searchConfig,
            bookmarks = mergedBookmarks(current.bookmarks, backup),
        )

        private fun SearchConfig.withIcons(iconOf: (SearchEngine) -> String?) =
            copy(engines = engines.map { it.copy(icon = iconOf(it)) })

        /**
         * A file from before #129 has only the quick access: it says what is pinned, and every
         * bookmark of this device stays, if only unpinned.
         */
        private fun mergedBookmarks(current: List<BookmarkItem>, backup: SettingsBackup): List<BookmarkItem> {
            if (backup.quickAccess == null && backup.bookmarks == null) return current
            val icons = current.associate { it.url to it.icon }
            val pinned = backup.quickAccess ?: current.filter { it.pinned }
            val others = backup.bookmarks ?: current
            return (pinned.map { it.copy(pinned = true) } + others.map { it.copy(pinned = false) })
                .distinctBy { it.url }
                .map { it.copy(icon = icons[it.url]) }
        }
    }
}
