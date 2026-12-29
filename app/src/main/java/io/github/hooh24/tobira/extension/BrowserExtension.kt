package io.github.hooh24.tobira.extension

import android.app.Activity
import android.content.Intent
import android.webkit.WebView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.hooh24.tobira.menu.ExtensionMenuItem
import io.github.hooh24.tobira.menu.ExtensionPieItem
import io.github.hooh24.tobira.menu.MenuAction
import io.github.hooh24.tobira.model.ContextMenuPayload
import io.github.hooh24.tobira.suggest.SuggestionCandidate

/**
 * A feature kept outside the browser itself (#82). Each edition lists its extensions in
 * `Extensions.installed`; the browser only knows the types in this file.
 */
interface BrowserExtension {
    /** Items for the ≡ menu. */
    val menuItems: List<ExtensionMenuItem> get() = emptyList()

    /**
     * The browser's own ≡ menu items that [menuItems] stand in for: not in the menu until the user adds them (#173).
     */
    val defaultHiddenActions: Set<MenuAction> get() = emptySet()

    /** Items for the long-press menus of links and images. */
    val pieItems: List<ExtensionPieItem> get() = emptyList()

    /** Rows on the settings top page. */
    val settingsEntries: List<SettingsEntry> get() = emptyList()

    /** Extra uBlacklist subscription URLs prepended to the default search filter lists. */
    val defaultSearchFilterUrls: List<String> get() = emptyList()

    /** Called once per browser activity; the session lives as long as [host]'s activity. */
    fun createSession(host: ExtensionHost): ExtensionSession
}

/** What the browser offers to an extension. */
interface ExtensionHost {
    val activity: Activity

    /** Opens [url] as if the user had picked it. */
    fun openUrl(url: String)

    /** Call when [ExtensionSession.suggestions] has changed. */
    fun onSuggestionsChanged()
}

/** An extension at work in one browser activity. All calls are on the main thread. */
interface ExtensionSession {
    /** One of the extension's [BrowserExtension.menuItems] was tapped. */
    fun onMenuItem(item: ExtensionMenuItem, page: MenuPage) = Unit

    /** One of the extension's [BrowserExtension.pieItems] was chosen for the link or image in [payload]. */
    fun onPieItem(item: ExtensionPieItem, payload: ContextMenuPayload) = Unit

    /** Pages to offer in the address bar; must return at once, so keep them cached. */
    fun suggestions(): List<SuggestionCandidate> = emptyList()

    /**
     * A good moment to reload [suggestions] in the background: shortly after launch and on every
     * edit of the address bar, so skip it while they are fresh.
     */
    fun refreshSuggestions() = Unit

    /**
     * Not called for private tabs (#88), and neither is [onPageFinished]: there an extension only
     * acts when the user picks one of its items.
     */
    fun onPageStarted(view: WebView) = Unit

    /** [url] is null on the new tab page. Not called for private tabs. */
    fun onPageFinished(view: WebView, url: String?) = Unit

    /** Closes any sheet the extension is showing; returns true if there was one. */
    fun dismissSheets(): Boolean = false
}

/** The active tab when a menu item was tapped; [url] is null on the new tab page. */
class MenuPage(val webView: WebView?, val url: String?, val title: String)

/** A row on the settings top page; [onClick] gets the settings activity. */
class SettingsEntry(
    @DrawableRes val icon: Int,
    @StringRes val label: Int,
    val onClick: (Activity) -> Unit,
) {
    /** A row that opens the settings screen [target]. */
    constructor(@DrawableRes icon: Int, @StringRes label: Int, target: Class<out Activity>) :
        this(icon, label, { activity -> activity.startActivity(Intent(activity, target)) })
}
