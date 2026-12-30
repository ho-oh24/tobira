package io.github.hooh24.tobira.backup

import io.github.hooh24.tobira.adblock.UrlParts
import io.github.hooh24.tobira.browser.PageOrientation
import io.github.hooh24.tobira.browser.TextZoom
import io.github.hooh24.tobira.menu.PieContext
import io.github.hooh24.tobira.menu.SavedPieMenu
import io.github.hooh24.tobira.model.BookmarkItem
import io.github.hooh24.tobira.search.SearchConfig
import io.github.hooh24.tobira.search.SearchEngine
import io.github.hooh24.tobira.search.SearchEngines
import io.github.hooh24.tobira.storage.BookmarkStore
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.storage.readUpTo
import io.github.hooh24.tobira.theme.ColorTheme
import io.github.hooh24.tobira.theme.DisplayMode
import io.github.hooh24.tobira.ui.AddressBarPosition
import io.github.hooh24.tobira.ui.BarHeight
import io.github.hooh24.tobira.ui.TabBarPosition
import io.github.hooh24.tobira.ui.TabWidth
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/**
 * The backup file (#95): JSON with a version number. A setting added later is just another key,
 * which older files lack and older apps ignore; [VERSION] goes up only when an older app would
 * misread the file. Files are untrusted, so [decode] checks every size and type.
 */
object SettingsBackupFormat {
    const val VERSION = 1
    const val MAX_BYTES = 16 * 1024 * 1024

    private const val FORMAT = "tobira-settings"
    /** Longest list that can be saved, other than of bookmarks. */
    private const val MAX_ITEMS = 5_000
    private const val MAX_DEPTH = 16
    private const val MAX_URL = 8_192
    private const val MAX_TEXT = 1_000
    private const val MAX_ID = 100

    private val MENU_ID = Regex("[A-Za-z0-9_.-]{1,$MAX_ID}")
    private val HOST = Regex("[^\\s/?#@\\\\,\\p{Cntrl}]{1,255}")

    /** [altered] entries were left out, or lost the sign-in data in their URL. */
    class Encoded(val text: String, val altered: Int)

    // --- Writing ------------------------------------------------------------------------------

    /** Throws if the result could not be read back. */
    fun encode(backup: SettingsBackup): Encoded {
        val cleaned = Cleaner().run { clean(backup) to altered }
        val text = toJson(cleaned.first).toString(2)
        if (text.toByteArray(Charsets.UTF_8).size > MAX_BYTES) throw BackupException.Broken("too large")
        decode(text)
        return Encoded(text, cleaned.second)
    }

    /** Removes sign-in data and whatever [decode] would refuse. */
    private class Cleaner {
        var altered = 0

        fun clean(b: SettingsBackup): SettingsBackup = b.copy(
            menuOrder = b.menuOrder?.filter { MENU_ID.matches(it) }?.distinct(),
            menuHidden = b.menuHidden?.filter { MENU_ID.matches(it) }?.toSet(),
            adBlockAllowedHosts = b.adBlockAllowedHosts?.filter { HOST.matches(it) }?.toSet(),
            adBlockLists = b.adBlockLists?.let { cleanLists(it) },
            searchFilterLists = b.searchFilterLists?.let { cleanLists(it) },
            searchConfig = b.searchConfig?.let { cleanSearch(it) },
            quickAccess = b.quickAccess?.let { cleanBookmarks(it) },
            bookmarks = b.bookmarks?.let { cleanBookmarks(it) },
            pieMenus = b.pieMenus?.mapValues { (_, menu) ->
                SavedPieMenu(
                    order = menu.order.filter { MENU_ID.matches(it) }.distinct(),
                    hidden = menu.hidden.filter { MENU_ID.matches(it) }.toSet(),
                )
            },
        )

        private fun cleanBookmarks(items: List<BookmarkItem>): List<BookmarkItem> = items.mapNotNull { item ->
            cleanUrl(item.url)?.let { BookmarkItem(it, cleanText(item.title), item.createdAt.coerceAtLeast(0)) }
        }.distinctBy { it.url }

        private fun cleanLists(lists: List<ListEntry>): List<ListEntry> = lists.mapNotNull { list ->
            cleanUrl(list.url)?.let { ListEntry(it, cleanText(list.title), list.enabled) }
        }.distinctBy { it.url }

        private fun cleanSearch(config: SearchConfig): SearchConfig {
            val engines = config.engines.mapNotNull { e ->
                val url = cleanUrl(e.urlTemplate) ?: return@mapNotNull null
                e.copy(urlTemplate = url, name = cleanText(e.name)).takeIf {
                    SearchEngines.isValidTemplate(url) && isId(e.id) && isKeyword(e.keyword)
                }.also { if (it == null) altered++ }
            }.distinctBy { it.id }.distinctBy { it.keyword.lowercase() }
            val defaultId = config.defaultEngine?.id
            return SearchConfig(engines, defaultId.takeIf { id -> engines.any { it.id == id } })
        }

        private fun cleanUrl(url: String): String? {
            val stripped = UrlSecrets.strip(url.trim())
            val valid = isWebUrl(stripped)
            if (!valid || stripped != url.trim()) altered++
            return stripped.takeIf { valid }
        }

        private fun cleanText(text: String): String = UrlSecrets.strip(text).take(MAX_TEXT)
    }

    private fun toJson(b: SettingsBackup): JSONObject {
        val settings = JSONObject()
        settings.putOpt("nightMode", b.nightMode)
        settings.putOpt("textZoom", b.textZoom)
        settings.putOpt("tabListCards", b.tabListAsCards)
        settings.putOpt("tabListButton", b.tabListButton)
        settings.putOpt("colorTheme", b.colorTheme?.id)
        settings.putOpt("backgroundPlayback", b.backgroundPlayback)
        settings.putOpt("tabBarPortrait", b.tabBarPortrait?.id)
        settings.putOpt("tabBarLandscape", b.tabBarLandscape?.id)
        settings.putOpt("addressBarPosition", b.addressBarPosition?.id)
        settings.putOpt("hideBarsOnScroll", b.hideBarsOnScroll)
        settings.putOpt("swipeInOpenedOrder", b.swipeInViewedOrder)
        settings.putOpt("homeButton", b.homeButton)
        settings.putOpt("tabWidth", b.tabWidth)
        settings.putOpt("confirmDownloads", b.confirmDownloads)
        settings.putOpt("displayMode", b.displayMode?.id)
        settings.putOpt("pieMenuEnabled", b.pieMenuEnabled)
        settings.putOpt("pullToRefresh", b.pullToRefresh)
        settings.putOpt("rightEdgeForward", b.rightEdgeForward)
        settings.putOpt("videoDoubleTapSkip", b.videoDoubleTapSkip)
        settings.putOpt("tabBarHeight", b.tabBarHeight)
        settings.putOpt("addressBarHeight", b.addressBarHeight)
        settings.putOpt("screenOrientation", b.screenOrientation?.id)
        settings.put(
            "menu",
            JSONObject()
                .putOpt("order", b.menuOrder?.let { JSONArray(it) })
                .putOpt("hidden", b.menuHidden?.let { JSONArray(it.sorted()) }),
        )
        settings.putOpt("pieMenus", b.pieMenus?.let { pieMenusToJson(it) })
        settings.put(
            "home",
            JSONObject()
                .putOpt("logo", b.homeLogo)
                .putOpt("searchBox", b.homeSearchBox)
                .putOpt("quickAccess", b.homeQuickAccess)
                .putOpt("backgroundDim", b.homeBackgroundDim),
        )
        settings.put(
            "adBlock",
            JSONObject()
                .putOpt("enabled", b.adBlockEnabled)
                .putOpt("trackers", b.trackerBlockEnabled)
                .putOpt("allowedHosts", b.adBlockAllowedHosts?.let { JSONArray(it.sorted()) })
                .putOpt("lists", b.adBlockLists?.let { listsToJson(it) }),
        )
        settings.put(
            "searchFilter",
            JSONObject()
                .putOpt("enabled", b.searchFilterEnabled)
                .putOpt("lists", b.searchFilterLists?.let { listsToJson(it) }),
        )
        settings.putOpt(
            "searchEngines",
            b.searchConfig?.let { config ->
                val engines = config.engines.map {
                    JSONObject().put("id", it.id).put("keyword", it.keyword).put("name", it.name).put("url", it.urlTemplate)
                }
                JSONObject().putOpt("default", config.defaultId).put("engines", JSONArray(engines))
            },
        )
        settings.putOpt("quickAccess", b.quickAccess?.let { bookmarksToJson(it) })
        settings.putOpt("bookmarks", b.bookmarks?.let { bookmarksToJson(it) })
        return JSONObject().put("format", FORMAT).put("version", VERSION).put("settings", settings)
    }

    private fun pieMenusToJson(menus: Map<PieContext, SavedPieMenu>) = JSONObject().apply {
        for ((context, menu) in menus) {
            put(
                context.id,
                JSONObject().put("order", JSONArray(menu.order)).put("hidden", JSONArray(menu.hidden.sorted())),
            )
        }
    }

    private fun bookmarksToJson(items: List<BookmarkItem>) = JSONArray(
        items.map { JSONObject().put("url", it.url).put("title", it.title).put("createdAt", it.createdAt) },
    )

    private fun listsToJson(lists: List<ListEntry>) = JSONArray(
        lists.map { JSONObject().put("url", it.url).put("title", it.title).put("enabled", it.enabled) },
    )

    // --- Reading ------------------------------------------------------------------------------

    /** Reads at most [MAX_BYTES] of UTF-8 text. */
    fun read(input: InputStream): String {
        val bytes = input.readUpTo(MAX_BYTES + 1)
        if (bytes.size > MAX_BYTES) throw BackupException.Broken("too large")
        return try {
            // Unlike String(), this refuses bytes that are not UTF-8.
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        } catch (e: CharacterCodingException) {
            throw BackupException.Broken("not UTF-8")
        }
    }

    /** Throws [BackupException] unless all of [text] is usable. */
    fun decode(text: String): SettingsBackup {
        checkStructure(text)
        try {
            val root = JSONObject(text)
            if (root.opt("format") != FORMAT) broken("format")
            val version = root.opt("version") as? Int ?: broken("version")
            if (version < 1) broken("version")
            if (version > VERSION) throw BackupException.TooNew(version)
            return decodeSettings(root.section("settings") ?: broken("settings"))
        } catch (e: JSONException) {
            throw BackupException.Broken(e.message.orEmpty())
        }
    }

    private fun decodeSettings(settings: JSONObject): SettingsBackup {
        val menu = settings.section("menu")
        val home = settings.section("home")
        val adBlock = settings.section("adBlock")
        val searchFilter = settings.section("searchFilter")
        val backup = SettingsBackup(
            nightMode = settings.value<Boolean>("nightMode"),
            textZoom = settings.value<Int>("textZoom")
                ?.also { if (it !in TextZoom.MIN..TextZoom.MAX) broken("textZoom") },
            tabListAsCards = settings.value<Boolean>("tabListCards"),
            tabListButton = settings.value<Boolean>("tabListButton"),
            menuOrder = menu?.strings("order", MENU_ID)?.distinct(),
            menuHidden = menu?.strings("hidden", MENU_ID)?.toSet(),
            adBlockEnabled = adBlock?.value<Boolean>("enabled"),
            trackerBlockEnabled = adBlock?.value<Boolean>("trackers"),
            adBlockAllowedHosts = adBlock?.strings("allowedHosts", HOST)?.toSet(),
            adBlockLists = adBlock?.lists(),
            searchFilterEnabled = searchFilter?.value<Boolean>("enabled"),
            searchFilterLists = searchFilter?.lists(),
            searchConfig = settings.section("searchEngines")?.let { decodeSearch(it) },
            quickAccess = settings.bookmarks("quickAccess"),
            bookmarks = settings.bookmarks("bookmarks"),
            homeLogo = home?.value<Boolean>("logo"),
            homeSearchBox = home?.value<Boolean>("searchBox"),
            homeQuickAccess = home?.value<Boolean>("quickAccess"),
            homeBackgroundDim = home?.value<Int>("backgroundDim")
                ?.also { if (it !in 0..BrowserPrefs.MAX_HOME_DIM) broken("backgroundDim") },
            // A theme only a newer app has becomes the default.
            colorTheme = settings.value<String>("colorTheme")?.let { ColorTheme.fromId(it) },
            backgroundPlayback = settings.value<Boolean>("backgroundPlayback"),
            // Likewise a position only a newer app has.
            tabBarPortrait = settings.value<String>("tabBarPortrait")?.let { TabBarPosition.fromId(it) },
            tabBarLandscape = settings.value<String>("tabBarLandscape")?.let { TabBarPosition.fromId(it) },
            addressBarPosition = settings.value<String>("addressBarPosition")?.let { AddressBarPosition.fromId(it) },
            hideBarsOnScroll = settings.value<Boolean>("hideBarsOnScroll"),
            swipeInViewedOrder = settings.value<Boolean>("swipeInOpenedOrder"),
            pieMenus = settings.section("pieMenus")?.let { decodePieMenus(it) },
            homeButton = settings.value<Boolean>("homeButton"),
            tabWidth = settings.value<Int>("tabWidth")
                ?.also { if (it !in TabWidth.MIN..TabWidth.MAX) broken("tabWidth") },
            confirmDownloads = settings.value<Boolean>("confirmDownloads"),
            displayMode = settings.value<String>("displayMode")?.let { DisplayMode.fromId(it) },
            pieMenuEnabled = settings.value<Boolean>("pieMenuEnabled"),
            pullToRefresh = settings.value<Boolean>("pullToRefresh"),
            rightEdgeForward = settings.value<Boolean>("rightEdgeForward"),
            videoDoubleTapSkip = settings.value<Boolean>("videoDoubleTapSkip"),
            tabBarHeight = settings.barHeight("tabBarHeight", BarHeight.TAB_BAR),
            addressBarHeight = settings.barHeight("addressBarHeight", BarHeight.ADDRESS_BAR),
            screenOrientation = settings.value<String>("screenOrientation")?.let { PageOrientation.fromId(it) },
        )
        if (backup == SettingsBackup()) broken("no settings")
        return backup
    }

    /** A pie menu only a newer app has is left out. */
    private fun decodePieMenus(menus: JSONObject): Map<PieContext, SavedPieMenu>? = buildMap {
        for (context in PieContext.entries) {
            val menu = menus.section(context.id) ?: continue
            put(
                context,
                SavedPieMenu(
                    order = menu.strings("order", MENU_ID)?.distinct() ?: broken("order"),
                    hidden = menu.strings("hidden", MENU_ID)?.toSet() ?: broken("hidden"),
                ),
            )
        }
    }.ifEmpty { null }

    private fun decodeSearch(o: JSONObject): SearchConfig {
        val engines = o.objects("engines") {
            val engine = SearchEngine(it.need("id"), it.need("keyword"), it.text("name").trim(), it.webUrl())
            if (!isId(engine.id) || !isKeyword(engine.keyword) || !SearchEngines.isValidTemplate(engine.urlTemplate)) {
                broken("engine")
            }
            engine
        } ?: broken("engines")
        if (engines.distinctBy { it.id }.size != engines.size) broken("engine id")
        if (engines.distinctBy { it.keyword.lowercase() }.size != engines.size) broken("engine keyword")
        val defaultId = o.value<String>("default")
        if (defaultId != null && engines.none { it.id == defaultId }) broken("default engine")
        return SearchConfig(engines, defaultId)
    }

    private fun JSONObject.lists(): List<ListEntry>? =
        objects("lists") { ListEntry(it.webUrl(), it.text("title"), it.need("enabled")) }?.distinctBy { it.url }

    private fun JSONObject.bookmarks(key: String): List<BookmarkItem>? = objects(key, BookmarkStore.MAX_ITEMS) {
        val url = it.webUrl()
        val createdAt = it.need<Number>("createdAt")
        if (createdAt !is Int && createdAt !is Long || createdAt.toLong() < 0) broken("createdAt")
        BookmarkItem(url, it.text("title"), createdAt.toLong())
    }?.distinctBy { it.url }

    /** Null when [key] is missing; a value of another type means the file is broken. */
    private inline fun <reified T> JSONObject.value(key: String): T? {
        if (!has(key)) return null
        return get(key) as? T ?: broken(key)
    }

    private fun JSONObject.barHeight(key: String, range: BarHeight): Int? =
        value<Int>(key)?.also { if (it !in range.min..range.max) broken(key) }

    private inline fun <reified T> JSONObject.need(key: String): T = value<T>(key) ?: broken(key)

    private fun JSONObject.section(key: String): JSONObject? = value(key)

    private fun JSONObject.text(key: String): String =
        need<String>(key).also { if (it.length > MAX_TEXT) broken(key) }

    private fun JSONObject.webUrl(): String = need<String>("url").also { if (!isWebUrl(it)) broken("url") }

    private fun JSONObject.array(key: String, max: Int = MAX_ITEMS): JSONArray? =
        value<JSONArray>(key)?.also { if (it.length() > max) broken(key) }

    private fun JSONObject.strings(key: String, pattern: Regex): List<String>? = array(key)?.let { array ->
        List(array.length()) { i ->
            (array.opt(i) as? String)?.takeIf { pattern.matches(it) } ?: broken(key)
        }
    }

    private fun <T> JSONObject.objects(key: String, max: Int = MAX_ITEMS, read: (JSONObject) -> T): List<T>? =
        array(key, max)?.let { array ->
            List(array.length()) { i -> read(array.opt(i) as? JSONObject ?: broken(key)) }
        }

    /**
     * Android's JSON parser recurses, so a file of only brackets would overflow the stack, and it
     * takes far more than JSON (comments, single quotes, text after the end). Refuses both.
     */
    private fun checkStructure(text: String) {
        var depth = 0
        var inString = false
        var escaped = false
        var closed = false
        var last = ' '
        for (c in text) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') continue
            if (closed) broken("text after the end")
            when (c) {
                '{', '[' -> if (++depth > MAX_DEPTH) broken("too deep")
                '}', ']' -> if (--depth <= 0) closed = true
                '"' -> if (last in "{[,:") inString = true else broken("quote")
                ':', ',', '+', '-', '.' -> Unit
                else -> if (c !in 'a'..'z' && c !in '0'..'9' && c != 'E') broken("syntax")
            }
            last = c
        }
        if (!closed) broken("cut off")
    }

    private fun isId(id: String) = id.isNotBlank() && id.length <= MAX_ID

    private fun isKeyword(keyword: String) = SearchEngines.isValidKeyword(keyword) && keyword.length <= MAX_ID

    /** Only web pages: `javascript:` and the like must not come in through a file. */
    fun isWebUrl(url: String): Boolean {
        val scheme = url.substringBefore("://", "").lowercase()
        return (scheme == "https" || scheme == "http") && url.length <= MAX_URL &&
            url.none { it.isISOControl() } && UrlParts.host(url) != null
    }

    private fun broken(what: String): Nothing = throw BackupException.Broken(what)
}
