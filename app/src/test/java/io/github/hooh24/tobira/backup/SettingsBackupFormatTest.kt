package io.github.hooh24.tobira.backup

import io.github.hooh24.tobira.adblock.FilterLists
import io.github.hooh24.tobira.adblock.FilterSubscription
import io.github.hooh24.tobira.browser.PageOrientation
import io.github.hooh24.tobira.menu.PieContext
import io.github.hooh24.tobira.menu.SavedPieMenu
import io.github.hooh24.tobira.model.BookmarkItem
import io.github.hooh24.tobira.search.SearchConfig
import io.github.hooh24.tobira.search.SearchEngine
import io.github.hooh24.tobira.search.SearchEngines
import io.github.hooh24.tobira.searchfilter.SearchResultFilter
import io.github.hooh24.tobira.storage.BookmarkStore
import io.github.hooh24.tobira.storage.PrefValues
import io.github.hooh24.tobira.theme.ColorTheme
import io.github.hooh24.tobira.theme.DisplayMode
import io.github.hooh24.tobira.ui.AddressBarPosition
import io.github.hooh24.tobira.ui.TabBarPosition
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SettingsBackupFormatTest {

    private val state = AppSettings.State(
        prefs = PrefValues(
            nightModeEnabled = false,
            textZoom = 130,
            tabListAsCards = true,
            tabListButton = false,
            menuOrder = listOf("settings", "reload", "an_extension_item"),
            menuHidden = setOf("share", "history"),
            adBlockEnabled = false,
            adBlockAllowedHosts = setOf("a.test", "[::1]", "日本.test"),
            searchFilterEnabled = false,
            homeLogo = false,
            homeSearchBox = false,
            homeQuickAccess = false,
            homeBackgroundDim = 15,
            colorTheme = ColorTheme.GREEN,
            backgroundPlayback = false,
            tabBarPortrait = TabBarPosition.HIDDEN,
            tabBarLandscape = TabBarPosition.LEFT,
            addressBarPosition = AddressBarPosition.TOP,
            hideBarsOnScroll = true,
            swipeInViewedOrder = true,
            homeButton = false,
            tabWidth = 40,
            confirmDownloads = false,
            displayMode = DisplayMode.LIGHT,
            pieMenuEnabled = false,
            pullToRefresh = false,
            videoDoubleTapSkip = false,
            tabBarHeight = 24,
            addressBarHeight = 72,
            screenOrientation = PageOrientation.LANDSCAPE,
            rightEdgeForward = true,
            pieMenus = mapOf(
                PieContext.LINK to SavedPieMenu(listOf("open_new_tab", "copy_link"), setOf("open_background", "an_extension_item")),
                PieContext.IMAGE to SavedPieMenu(),
                PieContext.IMAGE_LINK to SavedPieMenu(hidden = setOf("copy_image_url")),
                PieContext.SPLIT to SavedPieMenu(order = listOf("split_turn", "split_end", "split_swap")),
                PieContext.ADDRESS_BAR to SavedPieMenu(listOf("paste", "copy_url"), setOf("paste_and_go")),
            ),
        ),
        adLists = listOf(
            FilterLists.DEFAULTS[0].copy(lastUpdated = 5, ruleCount = 9),
            FilterSubscription(id = "u1", url = "https://lists.test/a.txt", title = "A \"[{\" \\", enabled = false),
        ) + FilterLists.TRACKERS.map { it.copy(enabled = false) },
        searchLists = listOf(SearchResultFilter.Subscription(id = "s1", url = "https://lists.test/b.txt", title = "B")),
        searchConfig = SearchConfig(
            listOf(SearchEngines.DEFAULTS[0], SearchEngine("e1", "k", "検索", "https://s.test/?key=%s", icon = "logo.png")),
            "e1",
        ),
        bookmarks = listOf(
            BookmarkItem("https://q.test/1", "[[[[[[[[[[[[[[[[[[[[ひとつ", 1_700_000_000_000, icon = "a.png", pinned = true),
            BookmarkItem("http://q.test/2", "", 0, pinned = true),
            BookmarkItem("https://b.test/1", "あとで読む", 1_700_000_000_001),
        ),
    )

    /** What another device has before restoring. */
    private val fresh = AppSettings.State(
        prefs = PrefValues(
            true, 100, false, true, emptyList(), emptySet(), true, emptySet(), true, true, true, true, 40, ColorTheme.ROSE, true,
            TabBarPosition.BOTTOM, TabBarPosition.BOTTOM, AddressBarPosition.BOTTOM, false, false,
            PieContext.entries.associateWith { SavedPieMenu(listOf("fresh"), setOf("fresh")) },
            homeButton = true, tabWidth = 148, confirmDownloads = true, displayMode = DisplayMode.DARK,
            pieMenuEnabled = true, pullToRefresh = true, videoDoubleTapSkip = true, tabBarHeight = 32, addressBarHeight = 44,
            screenOrientation = PageOrientation.AUTO, rightEdgeForward = false,
        ),
        adLists = FilterLists.DEFAULTS + FilterLists.TRACKERS,
        searchLists = SearchResultFilter.DEFAULT_SUBSCRIPTIONS,
        searchConfig = SearchEngines.DEFAULT_CONFIG,
        bookmarks = emptyList(),
    )

    private val encoded = SettingsBackupFormat.encode(AppSettings.toBackup(state))

    @Test
    fun roundTripRestoresEverySetting() {
        assertEquals(0, encoded.altered)
        val restored = AppSettings.merged(fresh, SettingsBackupFormat.decode(encoded.text))
        assertEquals(AppSettings.toBackup(state), AppSettings.toBackup(restored))
        assertEquals(state.prefs, restored.prefs)
        // The rules are not in the file, so a list new to this device starts without them.
        assertEquals(0L, restored.adLists[1].lastUpdated)
        assertNotEquals("u1", restored.adLists[1].id)
        assertEquals("easylist", restored.adLists[0].id)
    }

    @Test
    fun restoringOnTheSameDeviceKeepsDownloadedLists() {
        val restored = AppSettings.merged(state, SettingsBackupFormat.decode(encoded.text))
        assertEquals(state, restored)
    }

    @Test
    fun readsUtf8WithAndWithoutMark() {
        val bytes = encoded.text.toByteArray()
        assertEquals(encoded.text, SettingsBackupFormat.read(bytes.inputStream()))
        val mark = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertEquals(encoded.text, SettingsBackupFormat.read((mark + bytes).inputStream()))
    }

    @Test
    fun barHeightsOutOfRangeAreRefused() {
        for ((key, value) in listOf("tabBarHeight" to 23, "tabBarHeight" to 57, "addressBarHeight" to 35)) {
            val root = JSONObject(encoded.text)
            root.getJSONObject("settings").put(key, value)
            assertThrows(BackupException.Broken::class.java) { SettingsBackupFormat.decode(root.toString()) }
        }
    }

    /** Fails when something new gets written, so that it is looked at first. */
    @Test
    fun writesOnlyTheseKeys() {
        val root = JSONObject(encoded.text)
        val settings = root.getJSONObject("settings")
        assertEquals(setOf("format", "version", "settings"), root.keyNames())
        assertEquals(
            setOf("nightMode", "textZoom", "tabListCards", "tabListButton", "colorTheme", "backgroundPlayback", "tabBarPortrait", "tabBarLandscape", "addressBarPosition", "hideBarsOnScroll", "swipeInOpenedOrder", "homeButton", "tabWidth", "confirmDownloads", "displayMode", "pieMenuEnabled", "pullToRefresh", "videoDoubleTapSkip", "tabBarHeight", "addressBarHeight", "screenOrientation", "rightEdgeForward", "menu", "pieMenus", "home", "adBlock", "searchFilter", "searchEngines", "quickAccess", "bookmarks"),
            settings.keyNames(),
        )
        val adBlock = settings.getJSONObject("adBlock")
        assertEquals(setOf("order", "hidden"), settings.getJSONObject("menu").keyNames())
        val pieMenus = settings.getJSONObject("pieMenus")
        assertEquals(setOf("link", "image", "image_link", "split", "address_bar"), pieMenus.keyNames())
        for (key in pieMenus.keyNames()) assertEquals(setOf("order", "hidden"), pieMenus.getJSONObject(key).keyNames())
        assertEquals(
            setOf("logo", "searchBox", "quickAccess", "backgroundDim"),
            settings.getJSONObject("home").keyNames(),
        )
        assertEquals(setOf("enabled", "trackers", "allowedHosts", "lists"), adBlock.keyNames())
        assertEquals(setOf("enabled", "lists"), settings.getJSONObject("searchFilter").keyNames())
        assertEquals(setOf("url", "title", "enabled"), adBlock.getJSONArray("lists").getJSONObject(0).keyNames())
        val engines = settings.getJSONObject("searchEngines")
        assertEquals(setOf("default", "engines"), engines.keyNames())
        assertEquals(setOf("id", "keyword", "name", "url"), engines.getJSONArray("engines").getJSONObject(0).keyNames())
        assertEquals(setOf("url", "title", "createdAt"), settings.getJSONArray("quickAccess").getJSONObject(0).keyNames())
    }

    @Test
    fun signInDataInUrlsIsNotWritten() {
        val secret = "S3CRET"
        val result = SettingsBackupFormat.encode(
            AppSettings.toBackup(
                state.copy(
                    adLists = listOf(FilterSubscription("x", "https://me:$secret@l.test/a.txt")),
                    searchLists = listOf(SearchResultFilter.Subscription("y", "https://l.test/b.txt?token=$secret")),
                    searchConfig = SearchConfig(
                        listOf(SearchEngine("e", "e", "E", "https://s.test/?api_key=$secret&q=%s")),
                        "e",
                    ),
                    bookmarks = listOf(
                        BookmarkItem("https://q.test/#access_token=$secret", "https://q.test/#access_token=$secret", 1, pinned = true),
                        BookmarkItem("content://q.test/$secret", "local", 1),
                    ),
                ),
            ),
        )
        assertFalse(result.text, secret in result.text)
        assertEquals(5, result.altered)
        val decoded = SettingsBackupFormat.decode(result.text)
        assertEquals("https://s.test/?q=%s", decoded.searchConfig?.engines?.single()?.urlTemplate)
        assertEquals(listOf("https://q.test/"), decoded.quickAccess?.map { it.url })
    }

    @Test
    fun missingSettingsStayAsTheyAre() {
        val backup = SettingsBackupFormat.decode(file("""{"textZoom":150,"somethingNew":[1]}"""))
        assertNull(backup.quickAccess)
        val prefs = state.prefs.copy(textZoom = 150, colorTheme = ColorTheme.DEFAULT)
        assertEquals(state.copy(prefs = prefs), AppSettings.merged(state, backup))
    }

    @Test
    fun filesFromBeforeBookmarksOnlySayWhatIsPinned() {
        val old = SettingsBackupFormat.decode(
            file("""{"quickAccess":[{"url":"https://b.test/1","title":"B","createdAt":1},{"url":"https://new.test/","title":"N","createdAt":2}]}"""),
        )
        val merged = AppSettings.merged(state, old).bookmarks
        assertEquals(listOf("https://b.test/1", "https://new.test/"), merged.filter { it.pinned }.map { it.url })
        // Nothing saved on the device is lost.
        assertEquals(listOf("https://q.test/1", "http://q.test/2"), merged.filterNot { it.pinned }.map { it.url })
        assertEquals("a.png", merged.first { it.url == "https://q.test/1" }.icon)
        // An interrupted restore is run once more.
        assertEquals(merged, AppSettings.merged(state.copy(bookmarks = merged), old).bookmarks)
    }

    @Test
    fun asManyBookmarksAsTheStoreHoldsCanBeSaved() {
        val many = List(BookmarkStore.MAX_ITEMS) { BookmarkItem("https://many.test/some/longer/path/$it", "タイトル $it", 1) }
        val text = SettingsBackupFormat.encode(AppSettings.toBackup(state.copy(bookmarks = many))).text
        assertEquals(many, SettingsBackupFormat.decode(text).bookmarks)
    }

    @Test
    fun oldFilesAndUnknownColorThemesGiveTheDefault() {
        for (settings in listOf("""{"textZoom":150}""", """{"colorTheme":"from_the_future"}""")) {
            val backup = SettingsBackupFormat.decode(file(settings))
            assertEquals(ColorTheme.DEFAULT, AppSettings.merged(state, backup).prefs.colorTheme)
        }
    }

    @Test
    fun unknownTabBarPositionsGiveTheDefault() {
        val backup = SettingsBackupFormat.decode(file("""{"tabBarPortrait":"from_the_future"}"""))
        val prefs = AppSettings.merged(state, backup).prefs
        assertEquals(TabBarPosition.DEFAULT, prefs.tabBarPortrait)
        assertEquals("not in the file", state.prefs.tabBarLandscape, prefs.tabBarLandscape)
    }

    @Test
    fun unknownAddressBarPositionsGiveTheDefault() {
        val backup = SettingsBackupFormat.decode(file("""{"addressBarPosition":"from_the_future"}"""))
        val prefs = AppSettings.merged(state, backup).prefs
        assertEquals(AddressBarPosition.DEFAULT, prefs.addressBarPosition)
        assertTrue("not in the file", prefs.hideBarsOnScroll)
    }

    @Test
    fun pieMenusNotInTheFileStayAsTheyAre() {
        val backup = SettingsBackupFormat.decode(
            file("""{"pieMenus":{"image":{"order":["copy_image_url"],"hidden":[]},"from_the_future":[]}}"""),
        )
        val image = SavedPieMenu(order = listOf("copy_image_url"))
        assertEquals(mapOf(PieContext.IMAGE to image), backup.pieMenus)
        assertEquals(state.prefs.pieMenus + (PieContext.IMAGE to image), AppSettings.merged(state, backup).prefs.pieMenus)

        val old = SettingsBackupFormat.decode(file("""{"textZoom":150}"""))
        assertNull(old.pieMenus)
        assertEquals(state.prefs.pieMenus, AppSettings.merged(state, old).prefs.pieMenus)
    }

    @Test
    fun unusablePieItemIdsAreNotWritten() {
        val menus = mapOf(PieContext.LINK to SavedPieMenu(listOf("copy_link", "a b", "copy_link"), setOf("", "ok")))
        val text = SettingsBackupFormat.encode(AppSettings.toBackup(state.copy(prefs = state.prefs.copy(pieMenus = menus)))).text
        assertEquals(
            mapOf(PieContext.LINK to SavedPieMenu(listOf("copy_link"), setOf("ok"))),
            SettingsBackupFormat.decode(text).pieMenus,
        )
    }

    @Test
    fun trackerListsAreOnlyASwitch() {
        val backup = SettingsBackupFormat.decode(file("""{"adBlock":{"trackers":true,"lists":[]}}"""))
        assertEquals(FilterLists.TRACKERS, AppSettings.merged(state, backup).adLists)
    }

    @Test
    fun refusesNewerVersions() {
        try {
            SettingsBackupFormat.decode("""{"format":"tobira-settings","version":2,"settings":{"future":1}}""")
            fail()
        } catch (e: BackupException.TooNew) {
            assertEquals(2, e.version)
        }
    }

    @Test
    fun refusesBrokenFiles() {
        val text = encoded.text
        val broken = listOf(
            "", " ", "null", "[]", "{}", "<html></html>",
            text.dropLast(1), text.take(text.length / 2), "$text x", "$text{}",
            text.replace("tobira-settings", "other"),
            """{"format":"tobira-settings","settings":{"nightMode":true}}""",
            """{"format":"tobira-settings","version":0,"settings":{"nightMode":true}}""",
            """{"format":"tobira-settings","version":"1","settings":{"nightMode":true}}""",
            """{"format":"tobira-settings","version":1}""",
            "[".repeat(1_000_000),
            "{\"a\":".repeat(100_000),
            "{'\"':" + "[".repeat(100_000),
            file("{}"),
            file("""{"unknown":1}"""),
            file("""{"nightMode":"true"}"""),
            file("""{"nightMode":null}"""),
            file("""{"nightMode":1}"""),
            file("""{"textZoom":49}"""),
            file("""{"colorTheme":1}"""),
            file("""{"tabBarPortrait":1}"""),
            file("""{"addressBarPosition":1}"""),
            file("""{"hideBarsOnScroll":"true"}"""),
            file("""{"tabWidth":39}"""),
            file("""{"tabWidth":241}"""),
            file("""{"displayMode":true}"""),
            file("""{"textZoom":201}"""),
            file("""{"textZoom":1.5}"""),
            file("""{"menu":[]}"""),
            file("""{"menu":{"order":"reload"}}"""),
            file("""{"menu":{"order":["a,b"]}}"""),
            file("""{"menu":{"order":[1]}}"""),
            file("""{"pieMenus":[]}"""),
            file("""{"pieMenus":{}}"""),
            file("""{"pieMenus":{"link":[]}}"""),
            file("""{"pieMenus":{"link":{"order":["copy_link"]}}}"""),
            file("""{"pieMenus":{"link":{"order":["a,b"],"hidden":[]}}}"""),
            file("""{"pieMenus":{"link":{"order":[],"hidden":[1]}}}"""),
            file("""{"adBlock":{"allowedHosts":["https://a.test/"]}}"""),
            file("""{"adBlock":{"lists":[{"url":"file:///data/x","title":"","enabled":true}]}}"""),
            file("""{"adBlock":{"lists":[{"url":"https://a.test","title":""}]}}"""),
            file("""{"adBlock":{"lists":["https://a.test"]}}"""),
            file("""{"searchEngines":{"default":"a"}}"""),
            file("""{"searchEngines":{"default":"b","engines":[${engine("a", "a")}]}}"""),
            file("""{"searchEngines":{"engines":[${engine("a", "a")},${engine("a", "b")}]}}"""),
            file("""{"searchEngines":{"engines":[${engine("a", "a")},${engine("b", "A")}]}}"""),
            file("""{"searchEngines":{"engines":[${engine("a", "a b")}]}}"""),
            file("""{"searchEngines":{"engines":[{"id":"a","keyword":"a","name":"","url":"https://s.test/"}]}}"""),
            file("""{"quickAccess":[{"url":"javascript:alert(1)//://a.test","title":"","createdAt":1}]}"""),
            file("""{"quickAccess":[{"url":"https://a.test","title":"","createdAt":-1}]}"""),
            file("""{"quickAccess":[{"url":"https://a.test","title":"${"a".repeat(1_001)}","createdAt":1}]}"""),
            file("""{"menu":{"order":[${List(5_001) { "\"a\"" }.joinToString(",")}]}}"""),
        )
        for (input in broken) {
            try {
                SettingsBackupFormat.decode(input)
                fail("accepted: ${input.take(200)}")
            } catch (_: BackupException.Broken) {
            }
        }
    }

    @Test
    fun refusesOversizedAndNonTextFiles() {
        for (bytes in listOf(ByteArray(SettingsBackupFormat.MAX_BYTES + 1) { ' '.code.toByte() }, byteArrayOf(-1, -2, 0))) {
            try {
                SettingsBackupFormat.read(bytes.inputStream())
                fail()
            } catch (_: BackupException.Broken) {
            }
        }
    }

    @Test
    fun engineValidationAcceptsTheHelper() {
        val backup = SettingsBackupFormat.decode(file("""{"searchEngines":{"engines":[${engine("a", "a")}]}}"""))
        assertTrue(backup.searchConfig!!.engines.single().id == "a")
    }

    private fun JSONObject.keyNames(): Set<String> = keys().asSequence().toSet()

    private fun file(settings: String) = """{"format":"tobira-settings","version":1,"settings":$settings}"""

    private fun engine(id: String, keyword: String) =
        """{"id":"$id","keyword":"$keyword","name":"","url":"https://s.test/?q=%s"}"""
}
