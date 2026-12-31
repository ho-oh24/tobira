package io.github.hooh24.tobira

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.app.Activity
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.ValueCallback
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.children
import androidx.core.view.drawToBitmap
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import io.github.hooh24.tobira.adblock.AdBlocker
import io.github.hooh24.tobira.i18n.AppLanguages
import io.github.hooh24.tobira.i18n.refreshLabels
import io.github.hooh24.tobira.model.BookmarkItem
import io.github.hooh24.tobira.searchfilter.SearchResultFilter
import io.github.hooh24.tobira.browser.BlobDownloadBridge
import io.github.hooh24.tobira.browser.DownloadHelper
import io.github.hooh24.tobira.browser.ExternalNavigator
import io.github.hooh24.tobira.browser.HeldTouch
import io.github.hooh24.tobira.browser.LocalHtmlImporter
import io.github.hooh24.tobira.browser.PageOrientation
import io.github.hooh24.tobira.browser.PageSaver
import io.github.hooh24.tobira.browser.PartScroll
import io.github.hooh24.tobira.browser.PrivateMode
import io.github.hooh24.tobira.browser.PrivateProfiles
import io.github.hooh24.tobira.browser.SitePermissionController
import io.github.hooh24.tobira.browser.TabThumbnails
import io.github.hooh24.tobira.browser.TabWebViewManager
import io.github.hooh24.tobira.browser.TobiraWebView
import io.github.hooh24.tobira.browser.UrlResolver
import io.github.hooh24.tobira.databinding.ActivityMainBinding
import io.github.hooh24.tobira.databinding.DialogQuickAccessEditBinding
import io.github.hooh24.tobira.extension.BrowserExtension
import io.github.hooh24.tobira.extension.ExtensionHost
import io.github.hooh24.tobira.extension.ExtensionSession
import io.github.hooh24.tobira.extension.Extensions
import io.github.hooh24.tobira.extension.MenuPage
import io.github.hooh24.tobira.menu.ExtensionMenuItem
import io.github.hooh24.tobira.menu.ExtensionPieItem
import io.github.hooh24.tobira.menu.MenuAction
import io.github.hooh24.tobira.menu.MenuToggle
import io.github.hooh24.tobira.menu.PieAction
import io.github.hooh24.tobira.menu.PieContext
import io.github.hooh24.tobira.menu.PieItem
import io.github.hooh24.tobira.menu.PieItems
import io.github.hooh24.tobira.model.ContextMenuPayload
import io.github.hooh24.tobira.model.PersistedTabsSnapshot
import io.github.hooh24.tobira.model.TabState
import io.github.hooh24.tobira.pdf.PdfFiles
import io.github.hooh24.tobira.pdf.PdfRequest
import io.github.hooh24.tobira.pdf.PdfViewerActivity
import io.github.hooh24.tobira.search.EngineSelection
import io.github.hooh24.tobira.search.SearchConfig
import io.github.hooh24.tobira.search.SearchEngine
import io.github.hooh24.tobira.search.SearchEngines
import io.github.hooh24.tobira.settings.SettingsActivity
import io.github.hooh24.tobira.settings.SettingsDialogs
import io.github.hooh24.tobira.storage.BookmarkStore
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.storage.ClosedTabEntry
import io.github.hooh24.tobira.storage.ClosedTabStore
import io.github.hooh24.tobira.storage.EngineIconStore
import io.github.hooh24.tobira.storage.HistoryStore
import io.github.hooh24.tobira.storage.HomeImages
import io.github.hooh24.tobira.storage.SearchEngineStore
import io.github.hooh24.tobira.storage.TabStateStore
import io.github.hooh24.tobira.storage.TabStore
import io.github.hooh24.tobira.suggest.SuggestionCandidate
import io.github.hooh24.tobira.suggest.SuggestionEngine
import io.github.hooh24.tobira.suggest.SuggestionRow
import io.github.hooh24.tobira.suggest.SuggestionSource
import io.github.hooh24.tobira.theme.ColorThemes
import io.github.hooh24.tobira.theme.isDarkUi
import io.github.hooh24.tobira.theme.recreateItems
import io.github.hooh24.tobira.theme.refreshAccent
import io.github.hooh24.tobira.theme.reloadBackground
import io.github.hooh24.tobira.theme.systemBarStyle
import io.github.hooh24.tobira.theme.takeColorsOf
import io.github.hooh24.tobira.theme.themeColor
import io.github.hooh24.tobira.reader.ReaderActivity
import io.github.hooh24.tobira.reader.ReaderArticle
import io.github.hooh24.tobira.reader.ReaderArticles
import io.github.hooh24.tobira.ui.ActionListSheet
import io.github.hooh24.tobira.ui.AddressBarPosition
import io.github.hooh24.tobira.ui.AddressBarPreview
import io.github.hooh24.tobira.ui.BarHeight
import io.github.hooh24.tobira.ui.BarPlacement
import io.github.hooh24.tobira.ui.BarScrollDetector
import io.github.hooh24.tobira.ui.BookmarkListSheet
import io.github.hooh24.tobira.ui.BrowserMenuSheet
import io.github.hooh24.tobira.ui.ContextMenuSheet
import io.github.hooh24.tobira.ui.DownloadConfirmation
import io.github.hooh24.tobira.ui.DownloadListSheet
import io.github.hooh24.tobira.ui.EngineIcon
import io.github.hooh24.tobira.ui.FindInPageBar
import io.github.hooh24.tobira.ui.HistoryListSheet
import io.github.hooh24.tobira.ui.HomeBackgroundDrawable
import io.github.hooh24.tobira.ui.NewTabHeaderAdapter
import io.github.hooh24.tobira.ui.PageSnapshot
import io.github.hooh24.tobira.ui.PaneDrop
import io.github.hooh24.tobira.ui.PaneSide
import io.github.hooh24.tobira.ui.PieMenu
import io.github.hooh24.tobira.ui.PullIndicator
import io.github.hooh24.tobira.ui.QuickAccessAdapter
import io.github.hooh24.tobira.ui.SkipBubble
import io.github.hooh24.tobira.ui.SuggestionAdapter
import io.github.hooh24.tobira.ui.SwipeDismissLayout
import io.github.hooh24.tobira.ui.TabBarAdapter
import io.github.hooh24.tobira.ui.TabBarPosition
import io.github.hooh24.tobira.ui.TabListSheet
import io.github.hooh24.tobira.ui.TabSplit
import io.github.hooh24.tobira.ui.TabSwipeTarget
import io.github.hooh24.tobira.ui.TabViewOrder
import io.github.hooh24.tobira.ui.TextZoomDialog
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    /** The languages the views were given their texts in (#90). */
    private lateinit var shownLocales: LocaleList
    private lateinit var tabStore: TabStore
    private lateinit var tabStateStore: TabStateStore
    private lateinit var tabThumbnails: TabThumbnails
    private lateinit var bookmarkStore: BookmarkStore
    private lateinit var homeImages: HomeImages
    private val onHomeImagesChanged = {
        refreshNewTabPage()
        updateEngineSwitcher()
    }
    private lateinit var historyStore: HistoryStore
    private lateinit var closedTabStore: ClosedTabStore
    private lateinit var prefs: BrowserPrefs
    private lateinit var searchEngineStore: SearchEngineStore
    /** Reloaded in onResume so edits from the settings screen apply on return. */
    private var searchConfig: SearchConfig = SearchEngines.DEFAULT_CONFIG
    private lateinit var engineIconStore: EngineIconStore
    /** Search engine swiped to in the address bar (#104); back to the default when editing ends. */
    private val engineSelection = EngineSelection()
    private lateinit var webViewManager: TabWebViewManager
    private lateinit var tabBarAdapter: TabBarAdapter
    private lateinit var barPlacement: BarPlacement
    private lateinit var barScroll: BarScrollDetector
    /** From the settings, as of the last [applyBarSettings]. */
    private var hideBarsOnScroll = false

    /** Swipes on the address bar go by when the tabs were last looked at (#119), not by their places. */
    private var swipeInViewedOrder = false
    private var pullToRefresh = false
    private val tabViewOrder = TabViewOrder(
        latest = { tabs.maxOfOrNull { it.viewedAt } ?: 0L },
        setViewedAt = { tabId, time -> tabs.firstOrNull { it.id == tabId }?.viewedAt = time },
    )

    /** Only the page is on the screen (#163). */
    private var immersive = false
    private lateinit var pullIndicator: PullIndicator
    private lateinit var skipBubble: SkipBubble
    private lateinit var quickAccessAdapter: QuickAccessAdapter
    private lateinit var newTabHeaderAdapter: NewTabHeaderAdapter
    private lateinit var tabListSheet: TabListSheet
    private lateinit var browserMenuSheet: BrowserMenuSheet
    private lateinit var historyListSheet: HistoryListSheet
    private lateinit var bookmarkListSheet: BookmarkListSheet
    private val downloadListSheet = DownloadListSheet(this)
    private val downloadConfirmation = DownloadConfirmation(this)
    private lateinit var contextMenuSheet: ContextMenuSheet
    private lateinit var findInPageBar: FindInPageBar
    private lateinit var suggestionAdapter: SuggestionAdapter
    private lateinit var suggestionEngine: SuggestionEngine

    /** Features outside the browser itself (#82), each at work in this activity. */
    private lateinit var extensionSessions: Map<BrowserExtension, ExtensionSession>

    /** Ad blocking (#7); the WebView request filter. */
    private lateinit var adBlocker: AdBlocker

    private val tabs = mutableListOf<TabState>()
    private var activeTabIndex: Int = 0
    /**
     * Two tabs sharing the page area (#100). Kept while another tab is in front, so read it through
     * [shownSplit].
     */
    private var tabSplit: TabSplit? = null
    /** On the divider between them or on one of their tabs, when held. */
    private val barMenu = PieMenu(this)
    private val barMenuList = ActionListSheet(this)
    private var pendingRestoreSnapshot: PersistedTabsSnapshot? = null
    private var suggestionPrefetchScheduled = false

    /** Uptime when the address bar last gained focus; logged against IME appearance (#1). */
    private var addressBarFocusedAt = 0L
    private var imeVisible = false
    private var imeShownCount = 0

    // Address bar suggestions (#4).
    /** Text the address bar held when it gained focus; suggestions start once the user changes it. */
    private var focusBaselineText: String? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val saveTabsRunnable = Runnable { persistTabsNow() }
    /** [onPause] saved the tabs with their history and nothing changed since, so [onStop] need not. */
    private var savedOnPause = false
    private val autoDismissRestoreRunnable = Runnable { dismissRestoreBanner(persistFreshSession = false) }

    /** App launch waiting on the open-in-app overlay (#18). */
    private var pendingRedirectIntent: Intent? = null
    private var pendingRedirectApp: CharSequence? = null
    private val autoDismissRedirectRunnable = Runnable { dismissAppRedirectBanner() }
    /** URL whose duplicate tab the overlay offers to open (#61). */
    private var pendingDuplicateUrl: String? = null
    private var pendingDuplicatePrivate = false
    private val autoDismissDuplicateRunnable = Runnable { dismissDuplicateTabBanner() }
    /**
     * The tab closed most recently, kept until its undo overlay goes away (#22).
     * Its WebView stays alive (hidden) meanwhile so restoring keeps the page's back history.
     */
    private var recentlyClosedTab: ClosedTab? = null
    private var progressAnimator: ObjectAnimator? = null
    /** True while the bar runs to the end and fades out after a load completes. */
    private var progressFinishing = false
    private val progressFinishRunnable = Runnable { finishProgressBar() }
    private val autoDismissClosedTabRunnable = Runnable { discardRecentlyClosedTab() }

    /** The PDF whose viewer (#116) was started and is still in front, and one to show after it. */
    private var openedPdfUrl: String? = null
    private var waitingPdf: PdfRequest? = null

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback == null) return@registerForActivityResult

        val uris = extractFileChooserUris(result.resultCode, result.data)
        callback.onReceiveValue(uris)
    }

    private val readerLauncher = registerForActivityResult(ReaderActivity.Contract()) { link ->
        if (link != null) openInNewTab(link.url, isPrivate = link.isPrivate)
    }

    /** Takes the picture chosen for a quick access item while its edit dialog is open (#98). */
    private var onIconPicked: ((Uri) -> Unit)? = null
    private val iconPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onIconPicked?.invoke(uri)
    }

    override fun getResources(): Resources = AppLanguages.localized(super.getResources())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(systemBarStyle(), systemBarStyle())
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        shownLocales = resources.configuration.locales

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // Before Android 11 the manifest's adjustNothing also withholds the keyboard's insets,
            // which lift the address bar.
            @Suppress("DEPRECATION")
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        configureSystemBars()
        setupEdgeToEdgeInsets()

        tabStore = TabStore(File(filesDir, "tabs.json"))
        // Page history can hold form input, so it stays out of cloud backups (#94).
        tabStateStore = TabStateStore(File(noBackupFilesDir, "tab_states"))
        // So can pictures of the pages (#103).
        tabThumbnails = TabThumbnails(
            window = window,
            store = TabStateStore(File(noBackupFilesDir, "tab_thumbnails")),
            pageArea = { webView -> uncoveredPageArea(webView) },
        )
        bookmarkStore = BookmarkStore.forContext(this)
        homeImages = HomeImages.get(this)
        homeImages.addListener(onHomeImagesChanged)
        historyStore = HistoryStore(File(filesDir, "history.json"), LocalHtmlImporter.urlPrefix(this))
        closedTabStore = ClosedTabStore(File(filesDir, "closed_tabs.json"))
        prefs = BrowserPrefs(this)
        searchEngineStore = SearchEngineStore.forContext(this)
        searchConfig = searchEngineStore.load()
        engineIconStore = EngineIconStore(File(noBackupFilesDir, "engine_icons")) { updateEngineSwitcher() }
        engineIconStore.setEngines(searchConfig.engines)
        adBlocker = AdBlocker.get(this).also { it.start() }
        SearchResultFilter.get(this).start()

        extensionSessions = Extensions.installed.associateWith { it.createSession(extensionHost) }
        webViewManager = TabWebViewManager(
            activity = this,
            container = binding.webViewContainer,
            requestFilter = adBlocker,
            nightModeEnabled = prefs.nightModeEnabled,
            textZoomPercent = prefs.textZoom,
            extensions = extensionSessions.values.toList(),
            stateStore = tabStateStore,
            thumbnails = tabThumbnails,
            sitePermissions = SitePermissionController(this),
            backgroundPlayback = { prefs.backgroundPlayback },
            videoSkip = { prefs.videoDoubleTapSkip },
            callbacks = webViewCallbacks,
        )
        pullIndicator = PullIndicator(binding.webViewHost)
        skipBubble = SkipBubble(findViewById(android.R.id.content))
        binding.fullscreenContainer.onTouched = { event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) skipBubble.onTouch(event.rawX, event.rawY)
        }
        binding.fullscreenContainer.keepsPlaying = { webViewManager.mediaTabId != null }

        setupSheets()
        setupTabBar()
        setupSplitView()
        setupNewTabPage()
        setupRestoreBanner()
        setupSuggestions()
        setupAddressBar()
        setupBackNavigation()

        restoreTabsAndHandleLaunchIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        setPageOnly(false)
        if (intent.action == ACTION_SHOW_MEDIA_TAB) {
            webViewManager.mediaTabId?.let { id ->
                selectTab(tabs.indexOfFirst { it.id == id })
            }
        }
        extractIncomingUrl(intent)?.let { incomingUrl ->
            openIncomingUrl(incomingUrl)
        }
    }

    override fun onResume() {
        super.onResume()
        savedOnPause = false
        if (ColorThemes.apply(this)) refreshColors()
        refreshLanguageIfChanged()
        searchConfig = searchEngineStore.load()
        engineIconStore.setEngines(searchConfig.engines)
        onEngineChoiceChanged()
        // Changed in the settings, or by restoring a backup there (#95).
        bookmarkStore.reload()
        refreshNewTabPage()
        webViewManager.setNightMode(prefs.nightModeEnabled, activeTabOrNull())
        webViewManager.setTextZoom(prefs.textZoom)
        applyBarSettings()
        requestedOrientation = prefs.screenOrientation.requested
        webViewManager.onActivityResume()
        openedPdfUrl = null
        waitingPdf?.let {
            waitingPdf = null
            openedPdfUrl = it.url
            PdfViewerActivity.open(this, it)
        }
    }

    /** Turning the screen does not recreate the activity, so the pages stay as they are. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (ColorThemes.apply(this)) {
            refreshColors()
            // Otherwise onResume does this.
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                webViewManager.setNightMode(prefs.nightModeEnabled, activeTabOrNull())
            }
        }
        refreshLanguageIfChanged()
        applyBarSettings()
    }

    override fun onPause() {
        super.onPause()
        // The app may not come back before it is killed; the picture then serves the restored tab.
        shownTabs().forEach { webViewManager.captureThumbnail(it.id) }
        webViewManager.onActivityPause()
        tabViewOrder.onUsed()
        persistTabsNow(withHistory = true)
        savedOnPause = true
    }

    override fun onStop() {
        super.onStop()
        if (!savedOnPause) persistTabsNow(withHistory = true)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) tabThumbnails.trimMemory()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(saveTabsRunnable)
        mainHandler.removeCallbacks(autoDismissRestoreRunnable)
        mainHandler.removeCallbacks(autoDismissRedirectRunnable)
        mainHandler.removeCallbacks(autoDismissDuplicateRunnable)
        mainHandler.removeCallbacks(autoDismissClosedTabRunnable)
        mainHandler.removeCallbacks(prefetchSuggestionsRunnable)
        stopProgressAnimations()
        onIconPicked = null
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        dismissAllSheets()
        suggestionEngine.shutdown()
        webViewManager.destroyAll()
        engineIconStore.shutdown()
        homeImages.removeListener(onHomeImagesChanged)
        tabThumbnails.close()
        super.onDestroy()
    }

    /**
     * Recolors the views in place after the color theme (#106) or light and dark (#148) changed: recreating
     * the activity would reload the pages. Sheets and menus are created anew each time anyway.
     */
    private fun refreshColors() {
        configureSystemBars()
        binding.root.takeColorsOf(ActivityMainBinding.inflate(layoutInflater).root)
        binding.tabBarRow.refreshColors()
        binding.topBar.setBackgroundColor(themeColor(R.attr.themeBar))
        binding.bottomBar.setBackgroundColor(themeColor(R.attr.themeBar))
        binding.tabBarRow.setBackgroundColor(themeColor(R.attr.themeBar))
        binding.progressBar.progressDrawable = getDrawable(R.drawable.bg_progress_bar)
        binding.urlField.reloadBackground(urlFieldBackgroundFor(activeTabOrNull()))
        binding.urlInput.refreshAccent()
        binding.addressBar.refreshColors()
        binding.findBar.root.setBackgroundColor(themeColor(R.attr.themeBar))
        binding.findBar.findField.reloadBackground(R.drawable.bg_find_input)
        binding.findBar.findInput.refreshAccent()
        listOf(
            binding.closedTabBanner,
            binding.duplicateTabBanner,
            binding.appRedirectBanner,
            binding.restoreSessionBanner,
        ).forEach { it.reloadBackground(R.drawable.bg_restore_banner) }
        binding.suggestionRecycler.setBackgroundColor(themeColor(R.attr.themeBarElevated))
        binding.suggestionRecycler.recreateItems()
        binding.tabBarRecycler.recreateItems()
        binding.emptyTabView.recreateItems()
        binding.webViewContainer.refreshColors()
        refreshNewTabPage()
        tabListSheet.refreshColors()
    }

    /**
     * Puts the views into another language in place (#90): recreating the activity would reload the
     * pages and lose the private tabs. Sheets and menus are created anew each time anyway.
     */
    private fun refreshLanguageIfChanged() {
        val locales = resources.configuration.locales
        if (locales == shownLocales) return
        shownLocales = locales
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            // The system does not know of the choice, so WebView and the views have not been told.
            binding.root.dispatchConfigurationChanged(resources.configuration)
        }
        binding.refreshLabels()
        updateAddressBarAccessories()
        tabListSheet.refreshTexts()
        binding.suggestionRecycler.recreateItems()
        binding.tabBarRecycler.recreateItems()
        binding.emptyTabView.recreateItems()
        pendingRestoreSnapshot?.let { showRestoreMessage(it.tabs.size) }
        recentlyClosedTab?.let { showClosedTabMessage(it.tab) }
        if (pendingRedirectIntent != null) showRedirectMessage()
        webViewManager.onLanguageChanged()
    }

    private fun configureSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !isDarkUi
        controller.isAppearanceLightNavigationBars = !isDarkUi
    }

    private fun setupEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { _, windowInsets ->
            val systemBars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            logImeShownTiming(windowInsets.isVisible(WindowInsetsCompat.Type.ime()))

            binding.browserContainer.updatePadding(
                left = systemBars.left,
                top = systemBars.top,
                right = systemBars.right,
                bottom = 0,
            )
            binding.browserContainer.bottomInset = max(systemBars.bottom, ime.bottom)
            windowInsets
        }
    }

    /** Logs focus -> keyboard latency so a slow first focus (#1) shows up in logcat. */
    private fun logImeShownTiming(visible: Boolean) {
        if (visible == imeVisible) return
        imeVisible = visible
        if (!visible || addressBarFocusedAt == 0L || !binding.urlInput.hasFocus()) return
        imeShownCount++
        val elapsed = SystemClock.uptimeMillis() - addressBarFocusedAt
        addressBarFocusedAt = 0L
        Log.i(TAG, "address bar focus -> IME insets: ${elapsed}ms (#$imeShownCount)")
    }

    private fun setupSheets() {
        tabListSheet = TabListSheet(
            binding = binding.tabListSheet,
            page = binding.webViewHost,
            tabBarBelow = { binding.tabBarRow.takeIf { it.position == TabBarPosition.BOTTOM } },
            tabsProvider = { tabs },
            activeIndexProvider = { activeTabIndex },
            thumbnailFor = { tabId, url -> tabThumbnails.get(tabId, url) },
            newTabPicture = {
                PageSnapshot.draw(binding.emptyTabView, binding.webViewHost.width, binding.webViewHost.height).also {
                    // The picture laid it out for the whole area; its pane may be smaller.
                    if (shownSplit() != null) binding.emptyTabView.requestLayout()
                }
            },
            prefs = prefs,
            onSelectTab = { index -> showTabAt(index) },
            onCloseTab = { index -> closeTab(index) },
            onNewTab = { createNewTab(url = "", focusAddressBar = false) },
            undoBanner = binding.closedTabBanner,
            onScreenChanged = { syncPrivateMode() },
        )

        tabThumbnails.onChanged = { tabId -> tabListSheet.onThumbnailChanged(tabId) }

        browserMenuSheet = BrowserMenuSheet(this, prefs)

        historyListSheet = HistoryListSheet(
            context = this,
            historyProvider = { historyStore.getAll() },
            onOpenHistory = { entry -> openUrl(entry.url) },
            onDeleteHistory = { entry -> historyStore.remove(entry.url) },
            onClearHistory = { historyStore.clear() },
        )

        bookmarkListSheet = BookmarkListSheet(
            context = this,
            bookmarks = { bookmarkStore.newestFirst() },
            onOpen = { item -> openUrl(item.url) },
            onTogglePin = { item ->
                bookmarkStore.setPinned(item.url, !item.pinned)
                onBookmarksChanged()
            },
            onShowActions = { item -> showBookmarkActions(item) },
        )

        contextMenuSheet = ContextMenuSheet(this)

        findInPageBar = FindInPageBar(
            binding = binding.findBar,
            webViewProvider = { activeTabOrNull()?.let { webViewManager.getLiveWebView(it.id) } },
        )
    }

    private fun setupNewTabPage() {
        quickAccessAdapter = QuickAccessAdapter(
            onClickItem = { item -> openUrl(item.url) },
            onHoldItem = { item -> showBookmarkActions(item) },
            iconFor = { item -> homeImages.icon(item.icon) },
            onReordered = { items -> bookmarkStore.reorder(items.map { it.url }) },
        )
        // Input and suggestions live in the address bar only.
        newTabHeaderAdapter = NewTabHeaderAdapter(
            onClickSearchBox = { focusAddressBarForInput() },
            onClickBlank = { clearAllInputFocus() },
        )
        binding.emptyTabView.layoutManager = GridLayoutManager(this, 4).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int =
                    if (position < newTabHeaderAdapter.itemCount) spanCount else 1
            }
        }
        quickAccessAdapter.attachTo(binding.emptyTabView, newTabHeaderAdapter)

        // A list has no clicks of its own for the space around its items.
        val blankTaps = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    if (binding.emptyTabView.findChildViewUnder(e.x, e.y) == null) clearAllInputFocus()
                    return false
                }
            },
        )
        binding.emptyTabView.addOnItemTouchListener(
            object : RecyclerView.SimpleOnItemTouchListener() {
                override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                    blankTaps.onTouchEvent(e)
                    return false
                }
            },
        )
        refreshNewTabPage()
    }

    private fun setupRestoreBanner() {
        binding.btnRestoreSession.setOnClickListener {
            restorePendingSession()
        }
        binding.btnDismissRestore.setOnClickListener {
            dismissRestoreBanner(persistFreshSession = true)
        }
        binding.btnOpenRedirectApp.setOnClickListener {
            val intent = pendingRedirectIntent
            dismissAppRedirectBanner()
            if (intent != null) {
                ExternalNavigator.launchExternalApp(this, intent)
            }
        }
        binding.btnDismissRedirect.setOnClickListener { dismissAppRedirectBanner() }
        binding.btnOpenDuplicateTab.setOnClickListener {
            val url = pendingDuplicateUrl
            val isPrivate = pendingDuplicatePrivate
            dismissDuplicateTabBanner()
            if (url != null) {
                createNewTab(url = url, focusAddressBar = false, insertAfterActive = true, isPrivate = isPrivate)
            }
        }
        binding.btnDismissDuplicateTab.setOnClickListener { dismissDuplicateTabBanner() }
        binding.btnRestoreClosedTab.setOnClickListener { restoreRecentlyClosedTab() }
        binding.btnDismissClosedTab.setOnClickListener { discardRecentlyClosedTab() }
        binding.appRedirectBanner.onHidden = { binding.imgRedirectAppIcon.setImageDrawable(null) }

        // Swiping a banner away is the same as its close button (#45).
        setupBannerSwipe(binding.restoreSessionBanner, autoDismissRestoreRunnable, RESTORE_BANNER_TIMEOUT_MS) {
            dismissRestoreBanner(persistFreshSession = true)
        }
        setupBannerSwipe(binding.appRedirectBanner, autoDismissRedirectRunnable, REDIRECT_BANNER_TIMEOUT_MS) {
            dismissAppRedirectBanner()
        }
        setupBannerSwipe(binding.duplicateTabBanner, autoDismissDuplicateRunnable, DUPLICATE_BANNER_TIMEOUT_MS) {
            dismissDuplicateTabBanner()
        }
        setupBannerSwipe(binding.closedTabBanner, autoDismissClosedTabRunnable, CLOSED_TAB_BANNER_TIMEOUT_MS) {
            discardRecentlyClosedTab()
        }
    }

    /** The auto-dismiss timer waits while [banner] is being dragged and starts over if it is let go. */
    private fun setupBannerSwipe(
        banner: SwipeDismissLayout,
        autoDismiss: Runnable,
        timeoutMs: Long,
        onDismiss: () -> Unit,
    ) {
        banner.onDragStart = { mainHandler.removeCallbacks(autoDismiss) }
        banner.onDragCancel = { mainHandler.postDelayed(autoDismiss, timeoutMs) }
        banner.onSwipeDismiss = onDismiss
    }

    /** Asks before handing a page's redirect to another app, instead of jumping there (#18). */
    private fun showAppRedirectBanner(link: ExternalNavigator.ExternalLink.App) {
        pendingRedirectIntent = link.intent
        pendingRedirectApp = link.appLabel
        showRedirectMessage()
        binding.imgRedirectAppIcon.setImageDrawable(link.appIcon)
        binding.imgRedirectAppIcon.visibility = if (link.appIcon != null) View.VISIBLE else View.GONE
        binding.appRedirectBanner.show()
        mainHandler.removeCallbacks(autoDismissRedirectRunnable)
        mainHandler.postDelayed(autoDismissRedirectRunnable, REDIRECT_BANNER_TIMEOUT_MS)
    }

    private fun showRedirectMessage() {
        binding.txtRedirectMessage.text = pendingRedirectApp
            ?.let { getString(R.string.redirect_app_message, it) }
            ?: getString(R.string.redirect_app_message_generic)
    }

    /** Returns true if the overlay was showing. */
    private fun dismissAppRedirectBanner(): Boolean {
        mainHandler.removeCallbacks(autoDismissRedirectRunnable)
        pendingRedirectIntent = null
        pendingRedirectApp = null
        return binding.appRedirectBanner.hide()
    }

    /** For a quick access tile or a row of the bookmark list. */
    private fun showBookmarkActions(item: BookmarkItem) {
        val label = item.title.ifBlank { UrlResolver.formatForAddressBar(item.url) }
        MaterialAlertDialogBuilder(this)
            .setTitle(label)
            .setItems(
                arrayOf(
                    getString(R.string.action_edit),
                    getString(if (item.pinned) R.string.bookmark_unpin else R.string.bookmark_pin),
                    getString(R.string.bookmark_delete),
                ),
            ) { _, which ->
                when (which) {
                    0 -> showBookmarkEditDialog(item)
                    1 -> {
                        bookmarkStore.setPinned(item.url, !item.pinned)
                        onBookmarksChanged()
                    }
                    2 -> {
                        bookmarkStore.remove(item.url)
                        onBookmarksChanged()
                    }
                }
            }
            .show()
    }

    private fun showBookmarkEditDialog(item: BookmarkItem) {
        val dialogBinding = DialogQuickAccessEditBinding.inflate(layoutInflater)
        dialogBinding.inputQuickAccessTitle.setText(item.title)
        dialogBinding.inputQuickAccessUrl.setText(item.url)

        var icon = homeImages.icon(item.icon)
        var iconChanged = false
        var dialogDismissed = false
        fun showIcon() {
            QuickAccessAdapter.showIcon(dialogBinding.txtQuickAccessInitial, dialogBinding.imgQuickAccessIcon, item, icon)
            dialogBinding.btnQuickAccessIconReset.isVisible = icon != null
        }
        showIcon()
        dialogBinding.btnQuickAccessIconPick.setOnClickListener {
            iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        dialogBinding.btnQuickAccessIconReset.setOnClickListener {
            icon = null
            iconChanged = true
            showIcon()
        }
        onIconPicked = { uri ->
            homeImages.readIcon(uri) { picked ->
                if (dialogDismissed || isDestroyed) return@readIcon
                if (picked == null) {
                    Toast.makeText(this, R.string.toast_picture_failed, Toast.LENGTH_SHORT).show()
                } else {
                    icon = picked
                    iconChanged = true
                    showIcon()
                }
            }
        }

        fun save() {
            val url = UrlResolver.resolveInput(
                dialogBinding.inputQuickAccessUrl.text?.toString().orEmpty(),
                searchConfig.defaultTemplate,
            ) ?: return
            val title = dialogBinding.inputQuickAccessTitle.text?.toString().orEmpty()
            val iconName = if (iconChanged) icon?.let { homeImages.addIcon(it) } else item.icon
            if (bookmarkStore.update(item.url, url, title, iconName)) {
                onBookmarksChanged()
            }
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_edit)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.action_save) { _, _ -> save() }
            .setNegativeButton(R.string.action_cancel, null)
            .create()

        dialogBinding.inputQuickAccessUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE &&
                dialogBinding.inputQuickAccessUrl.text?.isNotBlank() == true
            ) {
                save()
                dialog.dismiss()
                true
            } else {
                false
            }
        }
        dialogBinding.inputQuickAccessUrl.doAfterTextChanged { text ->
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !text.isNullOrBlank()
        }
        dialog.setOnDismissListener {
            dialogDismissed = true
            onIconPicked = null
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
        dialogBinding.inputQuickAccessTitle.requestFocus()
        dialogBinding.inputQuickAccessTitle.selectAll()
    }

    private fun onBookmarksChanged() {
        refreshQuickAccess()
        bookmarkListSheet.refresh()
    }

    /** False, with a message, when no more bookmarks fit. */
    private fun hasRoomForBookmark(): Boolean {
        if (bookmarkStore.room > 0) return true
        val text = getString(R.string.toast_bookmarks_full, BookmarkStore.MAX_ITEMS)
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        return false
    }

    private fun toggleBookmark(url: String, title: String) {
        val added = !bookmarkStore.contains(url)
        if (added) {
            if (!hasRoomForBookmark()) return
            bookmarkStore.add(url, title)
        } else {
            bookmarkStore.remove(url)
        }
        onBookmarksChanged()
        Toast.makeText(
            this,
            if (added) R.string.toast_bookmark_added else R.string.toast_bookmark_removed,
            Toast.LENGTH_SHORT,
        ).show()
    }

    /** Pinning also bookmarks the page; unpinning leaves the bookmark. */
    private fun toggleQuickAccess(url: String, title: String) {
        val pin = !bookmarkStore.isPinned(url)
        if (bookmarkStore.contains(url)) {
            bookmarkStore.setPinned(url, pin)
        } else {
            if (!hasRoomForBookmark()) return
            bookmarkStore.add(url, title, pinned = true)
        }
        onBookmarksChanged()
        Toast.makeText(
            this,
            if (pin) R.string.toast_quick_access_added else R.string.toast_quick_access_removed,
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun refreshQuickAccess() {
        val items = bookmarkStore.pinned()
        // An unpinned bookmark keeps its icon for when it is pinned again.
        // The engines as saved: this also runs while the settings screen in front changes them.
        homeImages.keepIconsOf(bookmarkStore.getAll(), searchEngineStore.load())
        quickAccessAdapter.submit(
            if (prefs.homeQuickAccess) items else emptyList(),
            overPicture = homeImages.background != null,
        )
    }

    /** Applies the look chosen in the settings (#98). */
    private fun refreshNewTabPage() {
        newTabHeaderAdapter.show(logo = prefs.homeLogo, searchBox = prefs.homeSearchBox)
        val picture = homeImages.background
        if (picture == null) {
            binding.emptyTabView.setBackgroundResource(R.color.bg_canvas)
        } else {
            binding.emptyTabView.background = HomeBackgroundDrawable(picture, prefs.homeBackgroundDim)
        }
        refreshQuickAccess()
    }

    private fun setupTabBar() {
        tabBarAdapter = TabBarAdapter(
            onSelectTab = { index -> selectTab(index) },
            onCloseTab = { index -> closeTab(index) },
            onMoveTab = { from, to -> moveTab(from, to) },
            onMoveFinished = {
                refreshTabUi(scrollToActive = false)
                schedulePersistTabs()
            },
        )
        binding.tabBarRecycler.layoutManager = LinearLayoutManager(
            this,
            LinearLayoutManager.HORIZONTAL,
            false,
        )
        binding.tabBarRecycler.adapter = tabBarAdapter
        binding.tabBarRecycler.itemAnimator = null
        tabBarAdapter.attachTouchGestures(binding.tabBarRecycler)
        barPlacement = BarPlacement(
            tabBar = binding.tabBarRow,
            addressBar = binding.addressBar,
            line = binding.addressLine,
            browser = binding.browserContainer,
            top = binding.topBar,
            bottom = binding.bottomBar,
            side = binding.sideBar,
        )
        val density = resources.displayMetrics.density
        barScroll = BarScrollDetector(HIDE_BARS_SCROLL_DP * density, SHOW_BARS_SWIPE_DP * density)
        binding.browserContainer.onSettled = {
            activeWebView()?.let { followScroll(barScroll.onSettled(it.scrollY)) }
        }
        applyBarSettings()
    }

    /**
     * Puts the bars where the settings want them with the screen as it is turned now (#107, #138), and
     * back in sight.
     */
    private fun applyBarSettings() {
        hideBarsOnScroll = prefs.hideBarsOnScroll
        swipeInViewedOrder = prefs.swipeInViewedOrder
        pullToRefresh = prefs.pullToRefresh
        tabBarAdapter.tabWidth = prefs.tabWidth
        tabBarAdapter.tabHeight = prefs.tabBarHeight
        binding.tabBarRow.barHeight = prefs.tabBarHeight
        setAddressBarHeight(prefs.addressBarHeight)
        binding.btnHome.isVisible = prefs.homeButton
        revealBars(animate = false)
        val address = prefs.addressBarPosition
        val position = TabBarPosition.forOrientation(
            resources.configuration.orientation,
            portrait = prefs.tabBarPortrait,
            landscape = prefs.tabBarLandscape,
        )
        // Only a tab bar in a row opens the tab list with a swipe; else the button is all there is for that
        // (#102, #173).
        binding.btnTabCount.isVisible = prefs.tabListButton || position.isSide || position == TabBarPosition.HIDDEN
        if (position == binding.tabBarRow.position && address == binding.addressBar.position) return
        // It may move, and would lose the focus without the keyboard knowing.
        if (binding.urlInput.hasFocus()) clearAllInputFocus()
        barPlacement.apply(position, address)
        placeSuggestions()
        // Tabs in a row and in a column look different, so they are all made anew.
        binding.tabBarRecycler.stopScroll()
        binding.tabBarRecycler.adapter = null
        tabBarAdapter.position = position
        (binding.tabBarRecycler.layoutManager as LinearLayoutManager).orientation =
            if (position.isSide) LinearLayoutManager.VERTICAL else LinearLayoutManager.HORIZONTAL
        binding.tabBarRecycler.adapter = tabBarAdapter
        binding.tabBarRecycler.scrollToPosition(activeTabIndex)
        // An open tab list follows the page area, which may have moved without changing its size.
        binding.webViewHost.requestLayout()
    }

    /** In dp (#162). */
    private fun setAddressBarHeight(height: Int) {
        val density = resources.displayMetrics.density
        fun resize(view: View, heightDp: Int) {
            val px = (heightDp * density).roundToInt()
            if (view.layoutParams.height != px) view.updateLayoutParams { this.height = px }
        }
        resize(binding.addressBar, height)
        resize(binding.urlField, BarHeight.urlField(height))
        for (button in listOf(binding.btnHome, binding.btnTabCount, binding.btnMenu)) {
            resize(button, minOf(ADDRESS_BAR_BUTTON_DP, height))
        }
    }

    /** Brings back bars that scrolling hid (#138); without [animate] at once. */
    private fun revealBars(animate: Boolean = true) {
        barScroll.onShown()
        binding.browserContainer.showBars(animate)
    }

    private fun followScroll(action: BarScrollDetector.Action?) {
        when (action) {
            BarScrollDetector.Action.HIDE -> binding.browserContainer.hideBars()
            BarScrollDetector.Action.SHOW -> binding.browserContainer.showBars()
            null -> Unit
        }
    }

    private fun activeWebView(): TobiraWebView? =
        activeTabOrNull()?.let { webViewManager.getLiveWebView(it.id) } as? TobiraWebView

    /** Whether scrolling the active tab's page, or a part of it, may hide the bars (#138). */
    private fun canHideBars(scrollRoom: Int): Boolean =
        hideBarsOnScroll &&
            newTabPageTab()?.id != activeTabOrNull()?.id &&
            !binding.urlInput.hasFocus() &&
            !findInPageBar.isShowing() &&
            !tabListSheet.isOnScreen() &&
            !isMenuOpen() &&
            BarScrollDetector.isLongEnough(
                scrollRoom = scrollRoom,
                barsHeight = binding.browserContainer.barsHeight,
                minRoom = HIDE_BARS_MIN_ROOM_DP * resources.displayMetrics.density,
            )

    private fun isMenuOpen(): Boolean =
        barMenu.isShowing || barMenuList.isShowing || contextMenuSheet.isShowing() || browserMenuSheet.isShowing() ||
            bookmarkListSheet.isShowing() || historyListSheet.isShowing() || downloadListSheet.isShowing()

    /** Holding a tab and dragging it from the tab bar onto the page splits the page area (#100). */
    private fun setupSplitView() {
        var picture: Bitmap? = null
        binding.tabBarRow.heldTab = { tabBarAdapter.heldTabId }
        binding.tabBarRow.onCarryStart = { tabId ->
            clearAllInputFocus()
            tabListSheet.dismiss()
            picture = binding.tabBarRecycler
                .findViewHolderForAdapterPosition(tabs.indexOfFirst { it.id == tabId })
                ?.itemView
                ?.takeIf { it.isLaidOut && it.width > 0 }
                ?.drawToBitmap()
        }
        binding.tabBarRow.onCarryMove = { x, y -> binding.webViewContainer.showDrop(x, y, picture) }
        binding.tabBarRow.onCarryEnd = { tabId, x, y ->
            picture = null
            val drop = binding.webViewContainer.dropAt(x, y)
            binding.webViewContainer.hideDrop()
            if (drop != null) splitWith(tabId, drop)
        }
        binding.tabBarRow.onCarryCancel = {
            picture = null
            binding.webViewContainer.hideDrop()
        }

        binding.webViewContainer.sideOf = { view ->
            val tabId = if (view === binding.emptyTabView) newTabPageTab()?.id else (view.tag as? TabState)?.id
            tabId?.let { shownSplit()?.sideOf(it) }
        }
        binding.webViewContainer.onPaneTouched = { side -> activatePane(side) }
        binding.webViewContainer.onRatioChanged = { ratio -> tabSplit = tabSplit?.copy(ratio = ratio) }
        binding.webViewContainer.onPaneClosed = { side -> endSplit(keptId = tabSplit?.idAt(side.opposite)) }
        binding.webViewContainer.onDividerHeld = { touch -> showSplitMenu(touch) }
        // On release only: until then the finger may still move the tab or carry it off.
        binding.tabBarRow.onHeldTabReleased = { tabId, x, y ->
            val inSplit = tabSplit?.sideOf(tabId) != null
            if (inSplit) showSplitMenu(HeldTouch.released(x, y))
            inSplit
        }
    }

    /** Gives the whole page area to one tab of the split; the other one stays open. */
    private fun endSplit(keptId: String?) {
        tabSplit = null
        val kept = tabs.indexOfFirst { it.id == keptId }
        if (kept >= 0) activeTabIndex = kept
        activateCurrentTab(autoLoadUrl = true)
        schedulePersistTabs()
    }

    /** Another tab may be in front, with the split out of sight; then it can only be ended. */
    private fun showSplitMenu(touch: HeldTouch) {
        val split = tabSplit ?: return
        val isShown = shownSplit() != null
        val items = PieItems.visible(PieContext.SPLIT, prefs.pieMenu(PieContext.SPLIT))
            .filter { isShown || it == PieAction.SPLIT_END }
            .mapNotNull { splitMenuItem(it, split) }
        showBarMenu(items, touch)
    }

    private fun splitMenuItem(item: PieItem, split: TabSplit): PieMenu.Item? = when (item) {
        PieAction.SPLIT_END -> barMenu.item(R.string.pie_split_end, R.string.split_end, R.drawable.ic_fullscreen) {
            if (shownSplit() != null) endSplit(keptId = activeTabOrNull()?.id) else tabSplit = null
        }
        PieAction.SPLIT_SWAP -> {
            val icon = if (split.stacked) R.drawable.ic_swap_vertical else R.drawable.ic_swap_horizontal
            barMenu.item(R.string.pie_split_swap, R.string.split_swap, icon) {
                tabSplit = tabSplit?.swapped()
                updateEmptyTabVisibility()
            }
        }
        PieAction.SPLIT_TURN -> {
            val label = if (split.stacked) R.string.pie_split_side_by_side else R.string.pie_split_stacked
            val description = if (split.stacked) R.string.split_side_by_side else R.string.split_stacked
            val icon = if (split.stacked) R.drawable.ic_split_side_by_side else R.drawable.ic_split_stacked
            barMenu.item(label, description, icon) {
                tabSplit = tabSplit?.copy(stacked = !split.stacked)
                updateEmptyTabVisibility()
            }
        }
        else -> null
    }

    private fun showBarMenu(items: List<PieMenu.Item>, touch: HeldTouch, fanInOrder: Boolean = false) {
        revealBars()
        // As a list if the user wants it so (#161), or with no room for the pie in a tiny window.
        if (prefs.pieMenuEnabled && barMenu.show(items, touch, fanInOrder)) return
        barMenuList.show(header = null, items)
    }

    /** The first quick access items, without leaving the page (#105). False when there are none. */
    private fun showQuickAccessMenu(touch: HeldTouch): Boolean {
        val shortcuts = bookmarkStore.pinned().take(QUICK_ACCESS_MENU_ITEMS)
        if (shortcuts.isEmpty()) return false
        val items = buildList {
            shortcuts.forEach { item ->
                val label = QuickAccessAdapter.labelOf(item)
                val icon = homeImages.icon(item.icon)?.let { PieMenu.Icon.Picture(it) }
                    ?: PieMenu.Icon.Letter(QuickAccessAdapter.initialOf(item))
                add(
                    PieMenu.Item(label, label, icon) {
                        tabListSheet.dismiss()
                        openUrl(item.url)
                    },
                )
            }
            // Also with nothing more to see there, so that the others keep their places.
            if (prefs.homeQuickAccess) {
                add(barMenu.item(R.string.pie_quick_access_all, R.string.quick_access_all, R.drawable.ic_quick_access) { goHome() })
            }
        }
        showBarMenu(items, touch, fanInOrder = true)
        return true
    }

    /** Puts the tab in the pane it was dropped on, next to what is on the screen. */
    private fun splitWith(tabId: String, drop: PaneDrop) {
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index < 0) return
        val partnerId = TabSplit.partnerFor(tabId, activeTabOrNull()?.id, shownSplit(), drop)
            // The tab was in front by itself: the one used before it joins, or else a new one.
            ?: tabs.filter { it.id != tabId }.maxByOrNull { it.lastAccessedAt }?.id
            ?: TabState().also { tabs.add(index + 1, it) }.id
        tabSplit = TabSplit.of(tabId, partnerId, drop)
        activeTabIndex = index
        clearAllInputFocus()
        activateCurrentTab(autoLoadUrl = true)
        schedulePersistTabs()
    }

    private fun activatePane(side: PaneSide) {
        val index = tabs.indexOfFirst { it.id == shownSplit()?.idAt(side) }
        if (index < 0 || index == activeTabIndex) return
        activeTabIndex = index
        activateCurrentTab(autoLoadUrl = true)
        schedulePersistTabs()
    }

    /** The split on the screen: only while one of its tabs is the active one. */
    private fun shownSplit(): TabSplit? = tabSplit?.takeIf { split ->
        val partnerId = activeTabOrNull()?.let { split.partnerOf(it.id) }
        partnerId != null && tabs.any { it.id == partnerId }
    }

    /** The active tab, then the one beside it if the page area is split. */
    private fun shownTabs(): List<TabState> {
        val active = activeTabOrNull() ?: return emptyList()
        val besideId = shownSplit()?.partnerOf(active.id) ?: return listOf(active)
        return listOf(active) + tabs.filter { it.id == besideId }
    }

    /** The shown tab that has the new tab page on it. There is one such page, so the active tab goes first. */
    private fun newTabPageTab(): TabState? = shownTabs().firstOrNull { it.url.isBlank() && !it.openedByPage }

    private fun setupAddressBar() {
        binding.addressBar.canSwitchTab = { direction -> tabSwipeTarget(direction) != TabSwipeTarget.None }
        binding.addressBar.onSwipeToNextTab = { switchTabRelative(+1) }
        binding.addressBar.onSwipeToPreviousTab = { switchTabRelative(-1) }
        binding.addressBar.previewTab = { step -> previewAddressBar(step) }
        binding.addressBar.onUrlLongPress = { touch -> showAddressBarMenu(touch) }
        binding.engineSwitcher.onSwitch = { step ->
            engineSelection.move(searchConfig, step)
            onEngineChoiceChanged()
        }

        // Swap formatted -> raw URL before the IME starts input on the field, so focusing does not
        // trigger an extra restartInput round trip (see AddressBarEditText).
        binding.urlInput.beforeFocusGained = {
            // First, as this may change the active tab (#103).
            tabListSheet.dismiss()
            val rawUrl = activeTabOrNull()?.url.orEmpty()
            focusBaselineText = rawUrl
            if (binding.urlInput.text?.toString() != rawUrl) {
                binding.urlInput.setText(rawUrl)
            }
        }
        binding.urlInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) engineSelection.reset()
            updateAddressBarAccessories()
            if (hasFocus) {
                addressBarFocusedAt = SystemClock.uptimeMillis()
                tabListSheet.dismiss()
                findInPageBar.close()
                setPageOnly(false)
                revealBars()
                setAddressBarScrimVisible(true)
                binding.urlInput.post {
                    if (binding.urlInput.hasFocus()) {
                        binding.urlInput.selectAll()
                        // The tap itself may not have opened it: TextView skips that when its
                        // padding changed while taking focus, as the icons above do (#1).
                        showAddressBarKeyboard()
                    }
                }
                // Extensions only reload theirs once the user types (see refreshExtensionSuggestions).
                suggestionEngine.setCandidates(buildSuggestionCandidates())
            } else {
                addressBarFocusedAt = 0L
                focusBaselineText = null
                setAddressBarScrimVisible(false)
                hideSuggestions()
                syncAddressBarText()
            }
        }
        // Address bar editing is modal (#10): any touch on the page area ends it and closes the
        // keyboard, and is consumed so it never reaches the page.
        binding.addressBarScrim.setOnTouchListener { view, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                clearAllInputFocus()
            } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                view.performClick()
            }
            true
        }
        binding.urlInput.doAfterTextChanged { onAddressBarTextChanged() }

        binding.urlInput.setOnEditorActionListener { _, actionId, event ->
            val isGoAction = actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isGoAction) {
                submitAddressBarInput()
                true
            } else {
                false
            }
        }

        binding.btnNewTab.setOnClickListener {
            createNewTab(url = "", focusAddressBar = false)
        }

        binding.btnQrScan.setOnClickListener { startQrScan() }

        binding.btnReload.setOnClickListener { reloadOrStop() }

        binding.btnSiteInfo.setOnClickListener { showSiteInfo() }

        binding.btnHome.setOnClickListener { goHome() }
        binding.addressBar.onHomeMenu = { touch -> showQuickAccessMenu(touch) }
        ViewCompat.replaceAccessibilityAction(
            binding.btnHome,
            AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
            getString(R.string.menu_quick_access),
            null,
        )

        binding.btnTabCount.setOnClickListener {
            if (tabListSheet.isShowing()) {
                clearAllInputFocus()
                tabListSheet.dismiss()
            } else {
                openTabList()
            }
        }
        binding.tabBarRow.onSwipeToPage = { openTabList() }

        binding.btnMenu.setOnClickListener { openBrowserMenu() }
        binding.addressBar.onSwipeToPage = ::openBrowserMenu
    }

    private fun openBrowserMenu() {
        if (browserMenuSheet.isShowing()) return
        clearAllInputFocus()
        tabListSheet.dismiss()
        showBrowserMenu()
    }

    private fun openTabList() {
        if (tabListSheet.isShowing()) return
        clearAllInputFocus()
        shownTabs().forEach { webViewManager.captureThumbnail(it.id) }
        // The list is fitted to the page between the bars.
        revealBars(animate = false)
        tabListSheet.show()
    }

    /**
     * Site info icon at the left end of the bar, the search engine's (#104) in its place while
     * editing, and QR button at the right end (#35). The QR
     * button is there while editing and, so it can be pressed without focusing, on an empty bar.
     * Otherwise a page is shown and the right end reloads it, or stops it while loading (#58).
     */
    private fun updateAddressBarAccessories() {
        val editing = binding.urlInput.hasFocus()
        val tab = activeTabOrNull()
        val url = tab?.url.orEmpty()
        val showQr = editing || url.isBlank()
        binding.btnQrScan.visibility = if (showQr) View.VISIBLE else View.GONE
        binding.btnReload.visibility = if (showQr) View.GONE else View.VISIBLE
        if (!showQr) {
            val loading = tab?.isLoading == true
            binding.btnReload.setImageResource(if (loading) R.drawable.ic_close else R.drawable.ic_refresh)
            binding.btnReload.contentDescription = getString(if (loading) R.string.cd_stop else R.string.cd_reload)
        }

        val siteIcon = if (editing) null else siteIconFor(tab)
        if (siteIcon == null) {
            binding.btnSiteInfo.visibility = View.GONE
        } else {
            binding.btnSiteInfo.setImageResource(siteIcon)
            binding.btnSiteInfo.visibility = View.VISIBLE
        }
        updateEngineSwitcher()
        val hasStartIcon = siteIcon != null || binding.engineSwitcher.visibility == View.VISIBLE
        val startPaddingPx = urlInputStartPaddingPx(hasStartIcon)
        if (binding.urlInput.paddingStart != startPaddingPx) {
            binding.urlInput.setPaddingRelative(
                startPaddingPx,
                binding.urlInput.paddingTop,
                binding.urlInput.paddingEnd,
                binding.urlInput.paddingBottom,
            )
        }
    }

    private fun siteIconFor(tab: TabState?): Int? = when (Uri.parse(tab?.url.orEmpty()).scheme?.lowercase()) {
        "https" -> R.drawable.ic_lock
        "http" -> R.drawable.ic_info
        else -> if (tab?.isPrivate == true) R.drawable.ic_private else null
    }

    private fun urlFieldBackgroundFor(tab: TabState?): Int =
        if (tab?.isPrivate == true) R.drawable.bg_url_input_private else R.drawable.bg_url_input

    /** Marks the address bar of a private tab, and keeps such tabs off the recent apps screen (#88). */
    private fun syncPrivateMode() {
        val tab = activeTabOrNull()
        val isPrivate = tab?.isPrivate == true
        if (binding.urlField.tag != isPrivate) {
            binding.urlField.tag = isPrivate
            binding.urlField.setBackgroundResource(urlFieldBackgroundFor(tab))
            val learning = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            val options = binding.urlInput.imeOptions
            binding.urlInput.imeOptions = if (isPrivate) options or learning else options and learning.inv()
        }
        val secret = PrivateMode.isWindowSecret(tabs, shownTabs(), tabListSheet.isOnScreen())
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        window.setFlags(if (secret) flag else 0, flag)
    }

    private fun urlInputStartPaddingPx(hasStartIcon: Boolean): Int {
        val padding = if (hasStartIcon) URL_INPUT_PADDING_WITH_ICON_DP else URL_INPUT_PADDING_DP
        return (padding * resources.displayMetrics.density).toInt()
    }

    /**
     * The bar of a tab next to the current one, seen while swiping (#77), as
     * [updateAddressBarAccessories] and [syncAddressBarText] will show it. Only reads the tab, so
     * its page is not touched.
     */
    private fun previewAddressBar(step: Int): AddressBarPreview? {
        val tab = when (val target = tabSwipeTarget(step)) {
            is TabSwipeTarget.Existing -> tabs[target.index]
            TabSwipeTarget.NewTab -> return AddressBarPreview(
                text = getString(R.string.new_tab_title),
                siteIcon = R.drawable.ic_add,
                textPaddingPx = urlInputStartPaddingPx(hasStartIcon = true),
                endButton = binding.btnQrScan,
                endIcon = R.drawable.ic_qr_scan,
                fieldBackground = R.drawable.bg_url_input,
            )
            TabSwipeTarget.None -> return null
        }
        val siteIcon = siteIconFor(tab)
        val showQr = tab.url.isBlank()
        return AddressBarPreview(
            text = UrlResolver.formatForAddressBar(tab.url),
            siteIcon = siteIcon,
            textPaddingPx = urlInputStartPaddingPx(hasStartIcon = siteIcon != null),
            endButton = if (showQr) binding.btnQrScan else binding.btnReload,
            endIcon = when {
                showQr -> R.drawable.ic_qr_scan
                tab.isLoading -> R.drawable.ic_close
                else -> R.drawable.ic_refresh
            },
            fieldBackground = urlFieldBackgroundFor(tab),
        )
    }

    /** Shows the engine the current input would search with (#104); hidden unless editing. */
    private fun updateEngineSwitcher() {
        val keywordEngine = SearchEngines.matchShortcut(
            binding.urlInput.text?.toString().orEmpty(),
            searchConfig.engines,
        )?.engine
        val engine = keywordEngine ?: engineSelection.current(searchConfig)
        if (engine == null || !binding.urlInput.hasFocus()) {
            binding.engineSwitcher.visibility = View.GONE
            return
        }
        // A keyword decides the engine, so swiping has nothing to change while there is one.
        val swipeable = keywordEngine == null
        binding.engineSwitcher.show(
            current = engineIcon(engine),
            choices = if (swipeable) searchConfig.engines.map(::engineIcon) else emptyList(),
            index = searchConfig.engines.indexOf(engine),
        )
        binding.engineSwitcher.visibility = View.VISIBLE
    }

    /** The logo the user chose (#152) goes before the site's own icon. */
    private fun engineIcon(engine: SearchEngine) = EngineIcon(
        engine.displayName,
        engine.initial,
        homeImages.icon(engine.icon) ?: engineIconStore.iconFor(engine),
    )

    /** The engine was swiped, or edited in the settings: brings the icon and the suggestions up to date. */
    private fun onEngineChoiceChanged() {
        updateAddressBarAccessories()
        if (!binding.urlInput.hasFocus()) return
        val text = binding.urlInput.text?.toString().orEmpty()
        if (text.isNotBlank() && text != focusBaselineText) suggestionEngine.query(text)
    }

    /** Connection security and certificate of the current page (#35). */
    private fun showSiteInfo() {
        clearAllInputFocus()
        val tab = activeTabOrNull() ?: return
        if (tab.url.isBlank()) {
            if (tab.isPrivate) {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.private_tab_title)
                    .setMessage(R.string.private_tab_info)
                    .setPositiveButton(R.string.action_ok, null)
                    .show()
            }
            return
        }
        val uri = Uri.parse(tab.url)
        val secure = uri.scheme.equals("https", ignoreCase = true)
        val lines = mutableListOf(
            getString(if (secure) R.string.site_info_secure else R.string.site_info_insecure),
        )
        val certificate = if (secure) webViewManager.getLiveWebView(tab.id)?.certificate else null
        if (certificate != null) {
            fun name(dn: android.net.http.SslCertificate.DName): String =
                listOf(dn.cName, dn.oName).filter { it.isNotBlank() }.distinct().joinToString(" / ")
            val dateFormat = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
            lines += ""
            name(certificate.issuedTo).takeIf { it.isNotEmpty() }?.let {
                lines += getString(R.string.site_info_issued_to, it)
            }
            name(certificate.issuedBy).takeIf { it.isNotEmpty() }?.let {
                lines += getString(R.string.site_info_issued_by, it)
            }
            val from = certificate.validNotBeforeDate
            val until = certificate.validNotAfterDate
            if (from != null && until != null) {
                lines += getString(R.string.site_info_validity, dateFormat.format(from), dateFormat.format(until))
            }
        }
        if (tab.isPrivate) lines += listOf("", getString(R.string.private_tab_info))
        MaterialAlertDialogBuilder(this)
            .setTitle(uri.host ?: tab.url)
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton(R.string.action_ok, null)
            .show()
    }

    /** Long-press menu of the address bar (#34), a pie menu (#141): copy the URL, paste, paste and open. */
    private fun showAddressBarMenu(touch: HeldTouch) {
        tabListSheet.dismiss()
        val url = activeTabOrNull()?.url.orEmpty()
        val clipText = clipboardText()
        val items = PieItems.visible(PieContext.ADDRESS_BAR, prefs.pieMenu(PieContext.ADDRESS_BAR)).mapNotNull { item ->
            val action: () -> Unit = when (item) {
                PieAction.COPY_URL -> if (url.isBlank()) return@mapNotNull null else ({ copyToClipboard(url) })
                PieAction.PASTE -> if (clipText == null) return@mapNotNull null else ({ pasteIntoAddressBar(clipText) })
                PieAction.PASTE_AND_GO -> if (clipText == null) return@mapNotNull null else ({
                    UrlResolver.resolveAddressInput(clipText, searchConfig)?.let { openUrl(it) }
                    Unit
                })
                else -> return@mapNotNull null
            }
            barMenu.item(item.shortLabel(PieContext.ADDRESS_BAR), item.label, item.icon, action)
        }
        if (items.isNotEmpty()) showBarMenu(items, touch, fanInOrder = true)
    }

    private fun pasteIntoAddressBar(text: String) {
        focusAddressBarForInput()
        // After the select-all the focus change posts.
        binding.urlInput.post { fillAddressBar(text) }
    }

    /** Clipboard text as a single address bar line, or null when there is none. */
    private fun clipboardText(): String? {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val text = clip.getItemAt(0).coerceToText(this)?.toString() ?: return null
        return text.replace(CLIPBOARD_NEWLINE_RE, " ").trim().takeIf { it.isNotEmpty() }
    }

    /** Home button (#35): the new tab page in the current tab; back returns to the page. */
    private fun goHome() {
        clearAllInputFocus()
        tabListSheet.dismiss()
        val tab = activeTabOrNull() ?: return
        if (tab.url.isBlank() && !tab.openedByPage) return
        dismissAppRedirectBanner()
        webViewManager.loadHome(tab)
        updateEmptyTabVisibility()
        syncAddressBarText()
        refreshTabUi(scrollToActive = false)
        schedulePersistTabs()
    }

    private fun setupSuggestions() {
        suggestionAdapter = SuggestionAdapter(
            onOpen = { row ->
                when (row) {
                    is SuggestionRow.Page -> openUrl(row.url)
                    is SuggestionRow.EngineSearch -> openUrl(row.url)
                }
            },
            onFill = { row ->
                when (row) {
                    is SuggestionRow.Page -> fillAddressBar(row.url)
                    is SuggestionRow.EngineSearch -> Unit
                }
            },
        )
        binding.suggestionRecycler.layoutManager = LinearLayoutManager(this)
        placeSuggestions()
        binding.suggestionRecycler.adapter = suggestionAdapter
        binding.suggestionRecycler.itemAnimator = null
        suggestionEngine = SuggestionEngine { input, rows -> renderSuggestions(input, rows) }
    }

    /** Next to the address bar, with the best match, which is the first one, nearest to it. */
    private fun placeSuggestions() {
        // Not set up yet at the start.
        val list = binding.suggestionRecycler.layoutManager as? LinearLayoutManager ?: return
        val barAbove = binding.addressBar.position == AddressBarPosition.TOP
        list.reverseLayout = !barAbove
        suggestionAdapter.barAbove = barAbove
        binding.suggestionRecycler.updateLayoutParams<FrameLayout.LayoutParams> {
            gravity = if (barAbove) Gravity.TOP else Gravity.BOTTOM
        }
    }

    private fun setAddressBarScrimVisible(visible: Boolean) {
        val scrim = binding.addressBarScrim
        scrim.animate().cancel()
        if (visible) {
            // No fade-in: animating a full-screen overlay over the WebView while the keyboard
            // comes up delayed the keyboard by tens of ms (#1). Fading out is off that path.
            scrim.alpha = 1f
            scrim.visibility = View.VISIBLE
        } else if (scrim.visibility == View.VISIBLE) {
            scrim.animate().alpha(0f).setDuration(SCRIM_FADE_MS)
                .withEndAction { scrim.visibility = View.GONE }
                .start()
        }
    }

    /**
     * Lets extensions reload their suggestions. That may start another app's process, so this
     * never runs at the moment the address bar gains focus, where it competed with bringing up
     * the keyboard (#1); it runs at startup idle and on typing.
     */
    private fun refreshExtensionSuggestions() {
        extensionSessions.values.forEach { it.refreshSuggestions() }
    }

    private fun buildSuggestionCandidates(): List<SuggestionCandidate> = buildList {
        bookmarkStore.getAll().forEach {
            val source = if (it.pinned) SuggestionSource.QUICK_ACCESS else SuggestionSource.BOOKMARK
            add(SuggestionCandidate(it.url, it.title, source, it.createdAt))
        }
        extensionSessions.values.forEach { addAll(it.suggestions()) }
        historyStore.getAll().forEach {
            add(SuggestionCandidate(it.url, it.title, SuggestionSource.HISTORY, it.visitedAt))
        }
    }

    private fun onAddressBarTextChanged() {
        if (!binding.urlInput.hasFocus()) {
            hideSuggestions()
            return
        }
        updateEngineSwitcher()
        val text = binding.urlInput.text?.toString().orEmpty()
        if (text.isBlank() || text == focusBaselineText) {
            hideSuggestions()
            return
        }
        refreshExtensionSuggestions()
        suggestionEngine.query(text)
    }

    private fun renderSuggestions(input: String, rows: List<SuggestionRow.Page>) {
        if (!binding.urlInput.hasFocus() || binding.urlInput.text?.toString() != input) return
        // Position 0 sits nearest the address bar: the engine shortcut (#5) or swiped engine (#104) goes first.
        val search = SearchEngines.matchEngine(input, searchConfig.engines, engineSelection.picked(searchConfig))
        val allRows: List<SuggestionRow> = if (search != null) {
            listOf(SuggestionRow.EngineSearch(search.engine.displayName, search.query, search.url)) + rows
        } else {
            rows
        }
        if (allRows.isEmpty()) {
            hideSuggestions()
            return
        }
        suggestionAdapter.submit(allRows)
        binding.suggestionRecycler.visibility = View.VISIBLE
        binding.suggestionRecycler.scrollToPosition(0)
    }

    private fun hideSuggestions() {
        suggestionEngine.cancel()
        if (binding.suggestionRecycler.visibility != View.GONE) {
            binding.suggestionRecycler.visibility = View.GONE
            suggestionAdapter.submit(emptyList())
        }
    }

    /** QR reader (#14). Google's code scanner shows its own camera UI; nothing is granted to us. */
    private fun startQrScan() {
        clearAllInputFocus()
        tabListSheet.dismiss()
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        val scanner = GmsBarcodeScanning.getClient(this, options)
        scanner.startScan()
            .addOnSuccessListener { barcode -> onQrScanned(barcode) }
            .addOnFailureListener { error ->
                if (isDestroyed) return@addOnFailureListener
                // Sideloaded installs get the scanner module on first use; fetch it now.
                if (error is MlKitException && error.errorCode == MlKitException.UNAVAILABLE) {
                    ModuleInstall.getClient(this)
                        .installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build())
                    Toast.makeText(this, R.string.toast_qr_preparing, Toast.LENGTH_SHORT).show()
                } else {
                    Log.w(TAG, "QR scan failed", error)
                    Toast.makeText(this, R.string.toast_qr_failed, Toast.LENGTH_SHORT).show()
                }
            }
    }

    /** Web URLs open right away; any other text goes into the address bar to search or edit. */
    private fun onQrScanned(barcode: Barcode) {
        if (isDestroyed) return
        val text = (barcode.url?.url ?: barcode.rawValue).orEmpty().trim()
        if (text.isEmpty()) return
        if (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)) {
            openUrl(text)
        } else {
            focusAddressBarForInput()
            fillAddressBar(text.replace('\n', ' '))
        }
    }

    /** Puts [url] into the address bar for further editing, keeping focus and the keyboard. */
    private fun fillAddressBar(url: String) {
        binding.urlInput.setText(url)
        binding.urlInput.setSelection(binding.urlInput.text?.length ?: 0)
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                private var fromRightEdge = false

                /** Android 14+, for gestures only. */
                override fun handleOnBackStarted(backEvent: BackEventCompat) {
                    fromRightEdge = backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT
                }

                override fun handleOnBackCancelled() {
                    fromRightEdge = false
                }

                override fun handleOnBackPressed() {
                    val forward = fromRightEdge && prefs.rightEdgeForward
                    fromRightEdge = false
                    // Priority: fullscreen -> URL/search edit -> sheets -> find in page (#85)
                    // -> only the page on the screen (#163) -> WebView goBack -> close the tab (#21) -> exit.
                    if (customView != null) {
                        hideCustomView()
                        return
                    }
                    if (binding.urlInput.hasFocus()) {
                        clearAllInputFocus()
                        return
                    }
                    if (dismissAnyShowingSheet()) {
                        return
                    }
                    if (findInPageBar.close()) {
                        return
                    }
                    if (immersive) {
                        setPageOnly(false)
                        return
                    }
                    if (dismissAppRedirectBanner()) {
                        return
                    }
                    if (dismissDuplicateTabBanner()) {
                        return
                    }
                    val activeWebView = activeTabOrNull()?.let { webViewManager.getLiveWebView(it.id) }
                    // What lies over the page closes from either edge; only the page itself goes forward (#172).
                    if (forward) {
                        activeWebView?.takeIf { it.canGoForward() }?.goBackOrForward(1)
                        return
                    }
                    if (activeWebView != null && activeWebView.canGoBack()) {
                        activeWebView.goBack()
                        return
                    }
                    // Backed past the first page: close the tab instead of the app (#21).
                    // A lone tab with a page becomes a new tab page; only a lone new tab page exits.
                    val activeTab = activeTabOrNull()
                    if (tabs.size > 1 || (activeTab != null && activeTab.url.isNotBlank())) {
                        closeTab(activeTabIndex)
                        return
                    }
                    finish()
                }
            },
        )
    }

    private fun restoreTabsAndHandleLaunchIntent(launchIntent: Intent?) {
        val snapshot = tabStore.load()
        val meaningfulTabs = snapshot.tabs.filter { it.url.isNotBlank() }
        val restorableIds = meaningfulTabs.map { it.id }
        tabStateStore.retainOnly(restorableIds)
        tabThumbnails.retainOnly(restorableIds)

        // Start fresh without auto-loading previous session tabs.
        tabs.clear()
        val incomingUrl = extractIncomingUrl(launchIntent)
        if (incomingUrl != null) {
            tabs.add(TabState(url = incomingUrl))
        } else {
            tabs.add(TabState())
        }
        activeTabIndex = 0

        if (meaningfulTabs.isNotEmpty()) {
            pendingRestoreSnapshot = PersistedTabsSnapshot(
                tabs = meaningfulTabs,
                activeIndex = snapshot.activeIndex.coerceIn(0, meaningfulTabs.lastIndex),
            )
            showRestoreBanner(meaningfulTabs.size)
        } else {
            pendingRestoreSnapshot = null
        }

        // Lazy init: create WebView ONLY for the currently active tab on startup.
        activateCurrentTab(autoLoadUrl = incomingUrl != null)
        clearAllInputFocus()
    }

    private fun showRestoreBanner(tabCount: Int) {
        showRestoreMessage(tabCount)
        binding.restoreSessionBanner.show()
        mainHandler.removeCallbacks(autoDismissRestoreRunnable)
        mainHandler.postDelayed(autoDismissRestoreRunnable, RESTORE_BANNER_TIMEOUT_MS)
    }

    private fun showRestoreMessage(tabCount: Int) {
        binding.txtRestoreMessage.text = getString(R.string.restore_session_message, tabCount)
    }

    private fun restorePendingSession() {
        mainHandler.removeCallbacks(autoDismissRestoreRunnable)
        binding.restoreSessionBanner.hide(animated = false)
        val snapshot = pendingRestoreSnapshot ?: return
        pendingRestoreSnapshot = null

        val restoredTabs = snapshot.tabs.map { saved ->
            TabState(
                id = saved.id,
                url = saved.url,
                title = saved.title,
                desktopMode = saved.desktopMode,
                viewedAt = saved.viewedAt,
            )
        }
        if (restoredTabs.isEmpty()) return

        val onlyBlankTabs = tabs.all { it.url.isBlank() }
        if (onlyBlankTabs) {
            for (old in tabs) {
                webViewManager.destroyTabWebView(old.id)
            }
            tabs.clear()
            tabs.addAll(restoredTabs)
            activeTabIndex = snapshot.activeIndex.coerceIn(0, tabs.lastIndex)
        } else {
            val baseIndex = tabs.size
            tabs.addAll(restoredTabs)
            activeTabIndex = (baseIndex + snapshot.activeIndex).coerceIn(0, tabs.lastIndex)
        }

        activateCurrentTab(autoLoadUrl = true)
        schedulePersistTabs()
    }

    private fun dismissRestoreBanner(persistFreshSession: Boolean) {
        mainHandler.removeCallbacks(autoDismissRestoreRunnable)
        binding.restoreSessionBanner.hide()
        pendingRestoreSnapshot = null
        // What is saved depends on it.
        savedOnPause = false
        if (persistFreshSession) {
            schedulePersistTabs()
        }
    }

    private fun openIncomingUrl(url: String) {
        val current = activeTabOrNull()
        if (tabs.size == 1 && current != null && current.url.isBlank() && !current.isPrivate) {
            loadUrlInActiveTab(url)
        } else {
            openInNewTab(url, insertAfterActive = false)
        }
    }

    private fun createNewTab(
        url: String,
        focusAddressBar: Boolean,
        insertAfterActive: Boolean = false,
        openedByPage: Boolean = false,
        isPrivate: Boolean = false,
    ): TabState {
        tabListSheet.close()
        val newTab = TabState(url = url, openedByPage = openedByPage, isPrivate = isPrivate)
        val insertIndex = if (insertAfterActive && tabs.isNotEmpty()) {
            (activeTabIndex + 1).coerceAtMost(tabs.size)
        } else {
            tabs.size
        }
        tabs.add(insertIndex, newTab)
        activeTabIndex = insertIndex

        activateCurrentTab(autoLoadUrl = url.isNotBlank())
        schedulePersistTabs()

        if (focusAddressBar) {
            focusAddressBarForInput()
        } else {
            clearAllInputFocus()
        }
        return newTab
    }

    /** ≡ menu "プライベート" (#88). */
    private fun openPrivateTab() {
        if (!PrivateProfiles.isSupported) {
            Toast.makeText(this, R.string.toast_private_tab_unsupported, Toast.LENGTH_LONG).show()
            return
        }
        createNewTab(url = "", focusAddressBar = false, insertAfterActive = true, isPrivate = true)
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        // Picking a tab closes the list, from the list and from the tab bar alike (#78).
        tabListSheet.close()
        clearAllInputFocus()
        showTabAt(index)
    }

    /** Leaves the input focus alone: the address bar gaining it can be what closed the list. */
    private fun showTabAt(index: Int) {
        if (index !in tabs.indices) return
        // The active tab is not on the screen yet if it became active while the list was open (#103).
        val shown = webViewManager.getLiveWebView(tabs[index].id)?.isVisible == true
        if (index == activeTabIndex && shown) return
        activeTabIndex = index
        activateCurrentTab(autoLoadUrl = true)
        schedulePersistTabs()
    }

    /** The active tab, or the one the open tab list would bring to the front (#103). */
    private fun selectedTabIndex(): Int = tabListSheet.selectedIndex().takeIf { it >= 0 } ?: activeTabIndex

    /** While a swipe on the address bar changes the tab; see [TabViewOrder]. */
    private var swipingTabs = false

    private fun switchTabRelative(delta: Int) {
        when (val target = tabSwipeTarget(delta)) {
            is TabSwipeTarget.Existing -> {
                swipingTabs = true
                selectTab(target.index)
                swipingTabs = false
            }
            TabSwipeTarget.NewTab -> createNewTab(url = "", focusAddressBar = false)
            TabSwipeTarget.None -> Unit
        }
    }

    private fun tabSwipeTarget(step: Int): TabSwipeTarget {
        val order = if (swipeInViewedOrder) {
            TabSwipeTarget.viewedOrder(tabs.map { it.viewedAt })
        } else {
            tabs.indices.toList()
        }
        return TabSwipeTarget.at(
            order = order,
            index = selectedTabIndex(),
            step = step,
            lastUnused = order.lastOrNull()?.let { tabs[it] }?.let { it.url.isBlank() && !it.openedByPage } == true,
        )
    }

    /** Moves a tab within the strip (#57); the active tab stays active wherever it goes. */
    private fun moveTab(from: Int, to: Int) {
        if (from !in tabs.indices || to !in tabs.indices || from == to) return
        val activeId = activeTabOrNull()?.id
        tabs.add(to, tabs.removeAt(from))
        activeTabIndex = tabs.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
    }

    /** Closing the active tab moves to its left neighbour (#29); the leftmost one moves right. */
    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        // The other tab of a split takes the whole area (#100).
        val besideId = if (index == activeTabIndex) shownSplit()?.partnerOf(tabs[index].id) else null
        val removed = tabs.removeAt(index)
        forgetSplitOf(removed.id)
        rememberClosedTab(removed, index)

        if (tabs.isEmpty()) {
            tabs.add(TabState())
            activeTabIndex = 0
            activateCurrentTab(autoLoadUrl = false)
            clearAllInputFocus()
        } else {
            activeTabIndex = when {
                besideId != null -> tabs.indexOfFirst { it.id == besideId }.coerceAtLeast(0)
                index < activeTabIndex -> activeTabIndex - 1
                index == activeTabIndex -> (index - 1).coerceAtLeast(0)
                else -> activeTabIndex
            }
            // Keep the tab bar where the user left it; no jump to the newly active tab (#68).
            activateCurrentTab(autoLoadUrl = true, scrollToActive = false)
        }
        schedulePersistTabs()
    }

    private fun forgetSplitOf(tabId: String) {
        if (tabSplit?.sideOf(tabId) != null) tabSplit = null
    }

    /** Holds [tab] for undo and shows the overlay; a blank tab has nothing worth restoring. */
    private fun rememberClosedTab(tab: TabState, index: Int) {
        discardRecentlyClosedTab()
        if (tab.url.isBlank()) {
            webViewManager.destroyTabWebView(tab.id)
            return
        }
        if (!tab.isPrivate) closedTabStore.record(tab.url, tab.title)
        // Hide and pause now; the next showTab would too, but the empty-tab path may not show one.
        webViewManager.suspendTab(tab.id)
        recentlyClosedTab = ClosedTab(tab, index)
        showClosedTabMessage(tab)
        binding.closedTabBanner.show()
        mainHandler.removeCallbacks(autoDismissClosedTabRunnable)
        mainHandler.postDelayed(autoDismissClosedTabRunnable, CLOSED_TAB_BANNER_TIMEOUT_MS)
    }

    private fun showClosedTabMessage(tab: TabState) {
        // The banner outlives the private tab's hold on the screen (#88), so it names no page.
        binding.txtClosedTabMessage.text = if (tab.isPrivate) {
            getString(R.string.closed_private_tab_message)
        } else {
            getString(R.string.closed_tab_message, tab.displayTitle(getString(R.string.new_tab_title)))
        }
    }

    private fun restoreRecentlyClosedTab() {
        val closed = recentlyClosedTab ?: return
        recentlyClosedTab = null
        hideClosedTabBanner()
        val tab = closed.tab
        if (!tab.isPrivate) closedTabStore.remove(tab.url)
        clearAllInputFocus()

        // Closing the last tab left a fresh blank tab behind; the restored tab replaces it.
        val current = activeTabOrNull()
        if (tabs.size == 1 && current != null && current.url.isBlank()) {
            tabs.clear()
            webViewManager.destroyTabWebView(current.id)
        }
        val insertIndex = closed.index.coerceIn(0, tabs.size)
        tabs.add(insertIndex, tab)
        activeTabIndex = insertIndex
        // The WebView may have been evicted meanwhile; then it comes back from the saved history.
        activateCurrentTab(autoLoadUrl = true)
        schedulePersistTabs()
    }

    /** ≡ menu "閉じたタブ" (#55): the closed tabs, newest first; picking one reopens it. */
    private fun showRecentlyClosedTabs() {
        val entries = closedTabStore.getAll()
        if (entries.isEmpty()) {
            Toast.makeText(this, R.string.recently_closed_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = entries.map { entry ->
            entry.title.ifBlank { UrlResolver.formatForAddressBar(entry.url) }
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.recently_closed_title)
            .setItems(labels) { _, which -> entries.getOrNull(which)?.let { reopenClosedTab(it) } }
            .setNeutralButton(R.string.action_clear_all) { _, _ -> closedTabStore.clear() }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun reopenClosedTab(entry: ClosedTabEntry) {
        // Still held for undo: restore it with its WebView and back history.
        if (recentlyClosedTab?.tab?.let { !it.isPrivate && it.url == entry.url } == true) {
            restoreRecentlyClosedTab()
            return
        }
        closedTabStore.remove(entry.url)
        val current = activeTabOrNull()
        if (tabs.size == 1 && current != null && current.url.isBlank() && !current.openedByPage && !current.isPrivate) {
            loadUrlInActiveTab(entry.url)
        } else {
            openInNewTab(entry.url)
        }
    }

    private fun discardRecentlyClosedTab() {
        mainHandler.removeCallbacks(autoDismissClosedTabRunnable)
        val closed = recentlyClosedTab
        recentlyClosedTab = null
        if (closed != null) webViewManager.destroyTabWebView(closed.tab.id)
        hideClosedTabBanner()
    }

    private fun hideClosedTabBanner() {
        mainHandler.removeCallbacks(autoDismissClosedTabRunnable)
        binding.closedTabBanner.hide()
    }

    private fun activateCurrentTab(autoLoadUrl: Boolean, scrollToActive: Boolean = true) {
        val tab = activeTabOrNull() ?: return
        if (swipingTabs) tabViewOrder.onSwipedTo(tab.id) else tabViewOrder.onChosen(tab.id)
        pullIndicator.hide()
        // The open-in-app prompt belongs to the page that asked for it.
        dismissAppRedirectBanner()
        findInPageBar.onActiveTabChanging()
        // Closing one card after another must not load a page each; the last one is shown on closing (#103).
        if (!tabListSheet.isChoosing()) webViewManager.showTab(tab, autoLoadUrl = autoLoadUrl)
        updateEmptyTabVisibility()
        syncProgressBar(tab, animate = false)
        syncAddressBarText()
        refreshTabUi(scrollToActive = scrollToActive)
        // After the tab that was left had its picture taken as it was on the screen. The finger may
        // be on the page, having chosen its pane, so not at once.
        revealBars()
    }

    /**
     * Where [webView] is in the window, less the banners at its bottom, for its picture in the tab
     * list (#103). Null while the page is not on the screen or something else lies over it.
     */
    private fun uncoveredPageArea(webView: View): Rect? {
        if (!webView.isShown || webView.width <= 0 || webView.height <= 0) return null
        if (binding.addressBarScrim.isVisible ||
            binding.suggestionRecycler.isVisible ||
            binding.tabListSheet.root.isVisible
        ) {
            return null
        }
        val location = IntArray(2)
        webView.getLocationInWindow(location)
        val area = Rect(location[0], location[1], location[0] + webView.width, location[1] + webView.height)
        // The bars may be on their way over it (#138).
        binding.browserContainer.clipToShownPage(area)
        // In a split it may be beside the page (#100).
        val newTabPage = Rect()
        if (binding.emptyTabView.isVisible) {
            binding.emptyTabView.getLocationInWindow(location)
            newTabPage.set(
                location[0],
                location[1],
                location[0] + binding.emptyTabView.width,
                location[1] + binding.emptyTabView.height,
            )
            if (Rect.intersects(newTabPage, area)) return null
        }
        for (banner in binding.bottomBannerStack.children) {
            if (!banner.isVisible) continue
            banner.getLocationInWindow(location)
            area.bottom = minOf(area.bottom, location[1])
        }
        return area.takeIf { it.height() >= webView.height / 2 }
    }

    private fun loadUrlInActiveTab(url: String) {
        val tab = activeTabOrNull() ?: createNewTab(url = "", focusAddressBar = false)
        clearAllInputFocus()
        tabViewOrder.onUsed()
        tab.url = url
        updateEmptyTabVisibility()
        webViewManager.loadUrl(tab, url)
        syncAddressBarText()
        refreshTabUi(scrollToActive = false)
        schedulePersistTabs()
    }

    private fun submitAddressBarInput() {
        val raw = binding.urlInput.text?.toString().orEmpty()
        // Before losing focus, which drops the swiped engine.
        val resolved = UrlResolver.resolveAddressInput(
            rawInput = raw,
            config = searchConfig,
            picked = engineSelection.picked(searchConfig),
            uneditedText = focusBaselineText,
        )
        clearAllInputFocus()
        if (resolved != null) {
            openUrl(resolved)
        }
    }

    /**
     * Opens [url] picked by the user (address bar, history, an extension …) in the current tab. From
     * a new tab page, a page another tab already shows is not opened twice (#61): that tab comes
     * forward instead, the empty tab goes away, and the overlay offers to open it again anyway.
     * Not in a split (#100), where that would take away the pane the page was meant for.
     */
    private fun openUrl(url: String) {
        val current = activeTabOrNull()
        if (current != null && current.url.isBlank() && !current.openedByPage && shownSplit() == null) {
            val existing = findOpenTab(url, current.isPrivate)
            if (existing >= 0 && existing != activeTabIndex) {
                clearAllInputFocus()
                selectTab(existing)
                removeBlankTab(current.id)
                showDuplicateTabBanner(url, current.isPrivate)
                return
            }
        }
        loadUrlInActiveTab(url)
    }

    /** New tab for [url], unless a tab already shows it: then that one comes forward (#61). */
    private fun openInNewTab(url: String, insertAfterActive: Boolean = true, isPrivate: Boolean = false) {
        val existing = findOpenTab(url, isPrivate)
        if (existing >= 0) {
            selectTab(existing)
            showDuplicateTabBanner(url, isPrivate)
            return
        }
        createNewTab(url = url, focusAddressBar = false, insertAfterActive = insertAfterActive, isPrivate = isPrivate)
    }

    /**
     * New tab for [url] next to the current one, which stays in front with its input focus (#117).
     * Opens a second one for a page already open: bringing that tab forward would leave this page.
     */
    private fun openInBackgroundTab(url: String, isPrivate: Boolean) {
        val newTab = TabState(url = url, isPrivate = isPrivate)
        tabs.add((activeTabIndex + 1).coerceAtMost(tabs.size), newTab)
        webViewManager.loadInBackground(newTab)
        refreshTabUi(scrollToActive = false)
        schedulePersistTabs()
    }

    /** Among tabs of the same kind only: private and normal ones are signed in separately (#88). */
    private fun findOpenTab(url: String, isPrivate: Boolean): Int =
        tabs.indexOfFirst { it.isPrivate == isPrivate && UrlResolver.isSamePage(it.url, url) }

    /** Shows a PDF a page linked to (#116); one that arrives while another screen is in front waits. */
    private fun openPdf(request: PdfRequest) {
        // A double tap on the link.
        if (request.url == openedPdfUrl) return
        if (openedPdfUrl == null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            openedPdfUrl = request.url
            PdfViewerActivity.open(this, request)
        } else {
            waitingPdf = request
        }
    }

    /**
     * A PDF opens on a screen of its own and a download is no page (#145), so the tab goes back to the
     * page it still shows. A tab opened just for the file has none and goes away, with nothing to undo.
     */
    private fun leaveTabOfFile(tabId: String) {
        val index = tabs.indexOfFirst { it.id == tabId }
        val tab = tabs.getOrNull(index) ?: return
        val pageUrl = webViewManager.shownPageUrl(tabId)
        if (pageUrl != null) {
            tab.url = pageUrl
            syncAddressBarText()
            refreshTabUi(scrollToActive = false)
            schedulePersistTabs()
            return
        }
        // The last private tab takes its cookies along (#88), and the file may still need them.
        if (tab.isPrivate && tabs.count { it.isPrivate } == 1) return
        tab.url = ""
        closeTab(index)
    }

    /** Drops an empty tab left behind by [openUrl]; nothing to undo, so no overlay. */
    private fun removeBlankTab(tabId: String) {
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index < 0 || tabs.size <= 1 || index == activeTabIndex) return
        tabs.removeAt(index)
        forgetSplitOf(tabId)
        webViewManager.destroyTabWebView(tabId)
        if (index < activeTabIndex) activeTabIndex--
        refreshTabUi(scrollToActive = true)
        schedulePersistTabs()
    }

    private fun showDuplicateTabBanner(url: String, isPrivate: Boolean) {
        pendingDuplicateUrl = url
        pendingDuplicatePrivate = isPrivate
        binding.duplicateTabBanner.show()
        mainHandler.removeCallbacks(autoDismissDuplicateRunnable)
        mainHandler.postDelayed(autoDismissDuplicateRunnable, DUPLICATE_BANNER_TIMEOUT_MS)
    }

    /** Returns true if the overlay was showing. */
    private fun dismissDuplicateTabBanner(): Boolean {
        mainHandler.removeCallbacks(autoDismissDuplicateRunnable)
        pendingDuplicateUrl = null
        return binding.duplicateTabBanner.hide()
    }

    private fun focusAddressBarForInput() {
        // beforeFocusGained puts the raw URL in place; selectAllOnFocus selects it.
        binding.urlInput.requestFocus()
        showAddressBarKeyboard()
    }

    private fun showAddressBarKeyboard() {
        WindowCompat.getInsetsController(window, binding.urlInput).show(WindowInsetsCompat.Type.ime())
    }

    private val prefetchSuggestionsRunnable = Runnable {
        if (!isDestroyed) refreshExtensionSuggestions()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        findInPageBar.onWindowFocusChanged(hasFocus)
        if (hasFocus && !suggestionPrefetchScheduled) {
            suggestionPrefetchScheduled = true
            mainHandler.postDelayed(prefetchSuggestionsRunnable, SUGGESTION_PREFETCH_DELAY_MS)
        }
    }

    private fun clearAllInputFocus() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (binding.urlInput.hasFocus()) {
            binding.urlInput.clearFocus()
            imm.hideSoftInputFromWindow(binding.urlInput.windowToken, 0)
            syncAddressBarText()
        }
        findInPageBar.clearInputFocus()
        binding.browserContainer.requestFocus()
    }

    private fun syncAddressBarText() {
        updateAddressBarAccessories()
        if (binding.urlInput.hasFocus()) return
        val formatted = UrlResolver.formatForAddressBar(activeTabOrNull()?.url)
        if (binding.urlInput.text?.toString() != formatted) {
            binding.urlInput.setText(formatted)
        }
    }

    /** Also brings the panes up to date (#100), as the new tab page may be in one of them. */
    private fun updateEmptyTabVisibility() {
        val newTabPageTab = newTabPageTab()
        val active = activeTabOrNull()
        val split = shownSplit()
        binding.webViewContainer.showSplit(split, active?.let { split?.sideOf(it.id) })
        binding.emptyTabView.visibility = if (newTabPageTab != null) View.VISIBLE else View.GONE
        // It may have changed panes while staying visible.
        if (split != null && newTabPageTab != null) binding.emptyTabView.requestLayout()
        if (newTabPageTab != null && newTabPageTab.id == active?.id) {
            findInPageBar.close()
            setPageOnly(false)
            revealBars()
        }
    }

    /**
     * Mirrors [tab]'s load progress on the bar. With [animate] the bar glides toward each new value
     * and, once loading ends, runs to the end and fades out (#31); without it (tab switches) it jumps.
     *
     * Within one load the bar only moves forward, and the run to the end waits a moment: redirects
     * and onPageStarted report lower values or end and restart the load, which used to make the bar
     * run twice (#51).
     */
    private fun syncProgressBar(tab: TabState, animate: Boolean = true) {
        val bar = binding.progressBar
        val loading = tab.isLoading && tab.progress in 1..99
        if (loading) {
            val target = tab.progress * PROGRESS_SCALE
            // Loading resumed before the bar started to finish: carry on from where it is.
            bar.removeCallbacks(progressFinishRunnable)
            if (progressFinishing || bar.visibility != View.VISIBLE) {
                // A new load: start from zero rather than from the previous page's full bar.
                stopProgressAnimations()
                bar.progress = 0
                bar.alpha = 1f
                bar.visibility = View.VISIBLE
            }
            if (!animate) {
                progressAnimator?.cancel()
                bar.progress = target
            } else if (target > bar.progress) {
                animateProgressTo(target, PROGRESS_STEP_MS)
            }
            return
        }

        if (!animate || bar.visibility != View.VISIBLE) {
            stopProgressAnimations()
            bar.visibility = View.INVISIBLE
            bar.progress = 0
            return
        }
        if (progressFinishing) return
        bar.removeCallbacks(progressFinishRunnable)
        bar.postDelayed(progressFinishRunnable, PROGRESS_FINISH_DELAY_MS)
    }

    private fun finishProgressBar() {
        val bar = binding.progressBar
        if (progressFinishing || bar.visibility != View.VISIBLE) return
        progressFinishing = true
        animateProgressTo(bar.max, PROGRESS_FINISH_MS) {
            bar.animate()
                .alpha(0f)
                .setDuration(PROGRESS_FADE_OUT_MS)
                .withEndAction {
                    bar.visibility = View.INVISIBLE
                    bar.progress = 0
                    bar.alpha = 1f
                    progressFinishing = false
                }
                .start()
        }
    }

    private fun animateProgressTo(target: Int, durationMs: Long, onEnd: (() -> Unit)? = null) {
        progressAnimator?.cancel()
        val animator = ObjectAnimator.ofInt(binding.progressBar, "progress", binding.progressBar.progress, target)
            .setDuration(durationMs)
        animator.interpolator = DecelerateInterpolator()
        if (onEnd != null) {
            animator.addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) onEnd()
                }
            })
        }
        progressAnimator = animator
        animator.start()
    }

    private fun stopProgressAnimations() {
        progressAnimator?.cancel()
        progressAnimator = null
        binding.progressBar.removeCallbacks(progressFinishRunnable)
        binding.progressBar.animate().cancel()
        progressFinishing = false
    }

    private fun refreshTabUi(scrollToActive: Boolean) {
        syncPrivateMode()
        tabBarAdapter.submitTabs(tabs, activeTabIndex, shownTabs().getOrNull(1)?.id)
        binding.txtTabCount.text = if (tabs.size > 99) "∞" else tabs.size.toString()
        if (scrollToActive && activeTabIndex in tabs.indices && binding.tabBarRow.isVisible) {
            binding.tabBarRecycler.post {
                binding.tabBarRecycler.smoothScrollToPosition(activeTabIndex)
            }
        }
        if (tabListSheet.isShowing()) {
            tabListSheet.refresh()
        }
    }

    private fun showBrowserMenu() {
        // The menu goes next to the address bar, so that has to be in its place.
        revealBars(animate = false)
        val tab = activeTabOrNull()
        val webView = tab?.let { webViewManager.getLiveWebView(it.id) }
        val currentUrl = tab?.url?.takeIf { it.isNotBlank() }

        val state = BrowserMenuSheet.State(
            canGoForward = webView?.canGoForward() == true,
            isLoading = tab?.isLoading == true,
            hasUrl = currentUrl != null,
            isBookmarked = bookmarkStore.contains(currentUrl),
            isQuickAccess = bookmarkStore.isPinned(currentUrl),
            nightModeEnabled = prefs.nightModeEnabled,
            desktopModeEnabled = tab?.desktopMode == true,
            adBlockEnabled = adBlocker.enabled,
            adBlockActiveHere = adBlocker.isActiveFor(currentUrl),
            blockingPaused = adBlocker.paused,
            orientation = prefs.screenOrientation,
        )

        browserMenuSheet.show(state, binding.addressBar) { action ->
            when (action) {
                MenuAction.FORWARD -> webView?.takeIf { it.canGoForward() }?.goBackOrForward(1)
                MenuAction.RELOAD -> reloadOrStop()
                MenuAction.BOOKMARK -> currentUrl?.let { toggleBookmark(it, tab?.title.orEmpty()) }
                MenuAction.QUICK_ACCESS -> currentUrl?.let { toggleQuickAccess(it, tab?.title.orEmpty()) }
                MenuAction.FIND_IN_PAGE -> currentUrl?.let { findInPageBar.open() }
                MenuAction.SHARE -> currentUrl?.let {
                    ExternalNavigator.shareUrl(this, it, tab?.title.orEmpty())
                }
                MenuAction.OPEN_EXTERNAL -> currentUrl?.let {
                    ExternalNavigator.openInExternalBrowser(this, it)
                }
                MenuAction.BOOKMARK_LIST -> bookmarkListSheet.show()
                MenuAction.HISTORY -> historyListSheet.show()
                MenuAction.DOWNLOADS -> downloadListSheet.show()
                MenuAction.RECENTLY_CLOSED -> showRecentlyClosedTabs()
                MenuAction.PRIVATE_TAB -> openPrivateTab()
                MenuAction.NIGHT_MODE -> {
                    val enabled = !state.nightModeEnabled
                    prefs.nightModeEnabled = enabled
                    webViewManager.setNightMode(enabled, activeTabOrNull())
                }
                // Comes back as a uiMode change.
                MenuAction.DISPLAY_MODE -> SettingsDialogs(this, prefs, onChanged = {}).showDisplayModeDialog()
                MenuAction.DESKTOP_MODE -> activeTabOrNull()?.let { target ->
                    webViewManager.setDesktopMode(target, !state.desktopModeEnabled)
                    schedulePersistTabs()
                }
                MenuAction.TEXT_ZOOM -> TextZoomDialog.show(
                    activity = this,
                    initialPercent = prefs.textZoom,
                    hasPage = currentUrl != null,
                ) { percent ->
                    prefs.textZoom = percent
                    webViewManager.setTextZoom(percent)
                }
                MenuAction.ADD_TO_HOME -> currentUrl?.let { url ->
                    ExternalNavigator.pinShortcut(
                        context = this,
                        url = url,
                        title = tab?.title.orEmpty(),
                        favicon = tab?.favicon,
                    )
                }
                MenuAction.AD_BLOCK -> currentUrl?.let { url ->
                    val on = adBlocker.toggleSite(url)
                    Toast.makeText(
                        this,
                        if (on) R.string.toast_ad_block_site_on else R.string.toast_ad_block_site_off,
                        Toast.LENGTH_SHORT,
                    ).show()
                    webView?.reload()
                }
                MenuAction.READER -> if (tab != null && webView != null) openReader(tab, webView)
                MenuAction.FULLSCREEN -> currentUrl?.let {
                    setPageOnly(true)
                    Toast.makeText(this, R.string.toast_fullscreen_exit, Toast.LENGTH_SHORT).show()
                }
                MenuAction.ORIENTATION -> showOrientationDialog()
                MenuAction.SAVE_PAGE -> if (tab != null && webView != null && currentUrl != null) {
                    PageSaver.ask(this, webView, tab.displayTitle(currentUrl), listed = !tab.isPrivate)
                }
                MenuAction.BLOCK_OFF -> {
                    adBlocker.paused = !adBlocker.paused
                    Toast.makeText(
                        this,
                        if (adBlocker.paused) R.string.toast_block_off else R.string.toast_block_on,
                        Toast.LENGTH_SHORT,
                    ).show()
                    if (currentUrl != null) webView?.reload()
                }
                is MenuToggle -> flip(action)
                MenuAction.SETTINGS -> startActivity(Intent(this, SettingsActivity::class.java))
                is ExtensionMenuItem -> {
                    val page = MenuPage(webView, currentUrl, tab?.title.orEmpty())
                    extensionSessions.forEach { (extension, session) ->
                        if (action in extension.menuItems) session.onMenuItem(action, page)
                    }
                }
            }
        }
    }

    /** A setting switched from the ≡ menu (#163) applies at once. */
    private fun flip(toggle: MenuToggle) {
        val on = !toggle.setting.get(prefs)
        toggle.setting.set(prefs, on)
        applyBarSettings()
        refreshNewTabPage()
        webViewManager.onSettingsChanged()
        val message = if (on) R.string.toast_setting_on else R.string.toast_setting_off
        Toast.makeText(this, getString(message, getString(toggle.contentDescription)), Toast.LENGTH_SHORT).show()
    }

    /** Which way up the browser is, whatever the device does (#163). */
    private fun showOrientationDialog() {
        val choices = PageOrientation.entries
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.menu_orientation)
            .setSingleChoiceItems(
                choices.map { getString(it.label) }.toTypedArray(),
                choices.indexOf(prefs.screenOrientation),
            ) { dialog, which ->
                dialog.dismiss()
                prefs.screenOrientation = choices[which]
                requestedOrientation = choices[which].requested
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    /** Shows the page's article on its own (#167), if it has one. */
    private fun openReader(tab: TabState, webView: WebView) {
        val url = tab.url
        val library = resources.openRawResource(R.raw.readability).use { it.readBytes().decodeToString() }
        webView.evaluateJavascript(ReaderArticle.script(library)) { result ->
            // Gone elsewhere meanwhile.
            if (activeTabOrNull() !== tab || tab.url != url) return@evaluateJavascript
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@evaluateJavascript
            val article = ReaderArticle.parse(result, url, tab.title, PrivateProfiles.of(webView))
            if (article == null) {
                Toast.makeText(this, R.string.toast_reader_failed, Toast.LENGTH_SHORT).show()
            } else {
                readerLauncher.launch(ReaderArticles.put(article))
            }
        }
    }

    /** Leaves only the page on the screen, or brings everything back (#163). */
    private fun setPageOnly(on: Boolean) {
        if (immersive == on) return
        immersive = on
        revealBars(animate = false)
        binding.browserContainer.immersive = on
        updateSystemBars()
    }

    /** They are gone while a video or the page has the whole screen. */
    private fun updateSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (customView != null || immersive) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** Stops the active tab while it loads, reloads it otherwise (≡ menu and address bar #58). */
    private fun reloadOrStop() {
        clearAllInputFocus()
        val tab = activeTabOrNull() ?: return
        val webView = webViewManager.getLiveWebView(tab.id) ?: return
        if (tab.isLoading) {
            webView.stopLoading()
            tab.isLoading = false
            syncProgressBar(tab)
            syncAddressBarText()
        } else if (tab.url.isNotBlank()) {
            webView.reload()
        }
    }

    private fun showCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customView != null) {
            callback.onCustomViewHidden()
            return
        }
        customView = view
        customViewCallback = callback
        binding.fullscreenContainer.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        binding.fullscreenContainer.visibility = View.VISIBLE
        binding.browserContainer.visibility = View.GONE

        updateSystemBars()
    }

    private fun hideCustomView() {
        val view = customView ?: return
        binding.fullscreenContainer.removeView(view)
        binding.fullscreenContainer.visibility = View.GONE
        binding.browserContainer.visibility = View.VISIBLE
        customView = null
        val callback = customViewCallback
        customViewCallback = null
        callback?.onCustomViewHidden()
        updateSystemBars()
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("url", text))
        // Android 13+ shows its own clipboard confirmation; no extra toast.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.toast_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun dismissAnyShowingSheet(): Boolean {
        var dismissed = false
        if (barMenu.isShowing) {
            barMenu.dismiss()
            dismissed = true
        }
        if (barMenuList.isShowing) {
            barMenuList.dismiss()
            dismissed = true
        }
        if (contextMenuSheet.isShowing()) {
            contextMenuSheet.dismiss()
            dismissed = true
        }
        if (bookmarkListSheet.isShowing()) {
            bookmarkListSheet.dismiss()
            dismissed = true
        }
        if (historyListSheet.isShowing()) {
            historyListSheet.dismiss()
            dismissed = true
        }
        extensionSessions.values.forEach { if (it.dismissSheets()) dismissed = true }
        if (downloadListSheet.isShowing()) {
            downloadListSheet.dismiss()
            dismissed = true
        }
        if (browserMenuSheet.isShowing()) {
            browserMenuSheet.dismiss()
            dismissed = true
        }
        if (tabListSheet.isShowing()) {
            tabListSheet.dismiss()
            dismissed = true
        }
        return dismissed
    }

    private fun dismissAllSheets() {
        downloadConfirmation.dismiss()
        barMenu.dismiss()
        barMenuList.dismiss()
        contextMenuSheet.dismiss()
        bookmarkListSheet.dismiss()
        historyListSheet.dismiss()
        downloadListSheet.dismiss()
        extensionSessions.values.forEach { it.dismissSheets() }
        browserMenuSheet.dismiss()
        tabListSheet.close()
    }

    private fun activeTabOrNull(): TabState? = tabs.getOrNull(activeTabIndex)

    private fun schedulePersistTabs() {
        savedOnPause = false
        mainHandler.removeCallbacks(saveTabsRunnable)
        mainHandler.postDelayed(saveTabsRunnable, 400L)
    }

    /** [withHistory] also saves back/forward history (#94), too heavy for every page update. */
    private fun persistTabsNow(withHistory: Boolean = false) {
        mainHandler.removeCallbacks(saveTabsRunnable)
        // Preserve previous session on disk while the restore overlay is still pending and no new page was opened.
        if (pendingRestoreSnapshot != null && tabs.all { it.url.isBlank() || it.isPrivate }) {
            return
        }
        if (tabs.isNotEmpty()) {
            tabStore.save(tabs, activeTabIndex)
            // Blank tabs are not restored on the next start.
            if (withHistory) webViewManager.persistHistory(tabs.filter { it.url.isNotBlank() })
            // Tabs that can still come back, through either banner, keep their history.
            val restorableIds = pendingRestoreSnapshot?.tabs.orEmpty().map { it.id } +
                listOfNotNull(recentlyClosedTab?.tab?.id)
            val keptIds = tabs.map { it.id } + restorableIds
            tabStateStore.retainOnly(keptIds)
            tabThumbnails.retainOnly(keptIds)
        }
    }

    /** URL to open for a VIEW link, another app's "ウェブで検索" (#37), or shared text (#178). */
    private fun extractIncomingUrl(intent: Intent?): String? {
        when (intent?.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return null
                if (LocalHtmlImporter.isLocalFile(data)) {
                    // An HTML file from a file manager etc. (#50).
                    return LocalHtmlImporter.import(this, data) ?: run {
                        Toast.makeText(this, R.string.toast_open_html_failed, Toast.LENGTH_SHORT).show()
                        null
                    }
                }
                val scheme = data.scheme?.lowercase()
                return if (scheme == "http" || scheme == "https") data.toString() else null
            }
            Intent.ACTION_WEB_SEARCH, Intent.ACTION_SEARCH -> {
                val query = intent.getStringExtra(SearchManager.QUERY) ?: return null
                // Only http(s) URLs open directly; other schemes are searched as text.
                return UrlResolver.resolveExternalSearchInput(query, searchConfig.defaultTemplate)
            }
            Intent.ACTION_SEND -> {
                // Not getStringExtra: it returns null for styled text.
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
                return UrlResolver.resolveSharedText(text, searchConfig.defaultTemplate) ?: run {
                    // Such as a text file.
                    Toast.makeText(this, R.string.toast_shared_no_text, Toast.LENGTH_SHORT).show()
                    null
                }
            }
            else -> return null
        }
    }

    private fun extractFileChooserUris(resultCode: Int, data: Intent?): Array<Uri>? {
        if (resultCode != RESULT_OK || data == null) return null
        val raw = run {
            val clip = data.clipData
            if (clip != null && clip.itemCount > 0) {
                Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
            } else {
                WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            }
        } ?: return null
        val safe = raw.filter { uri -> uri != null && LocalHtmlImporter.isSafePickedUri(this, uri) }
        return if (safe.isEmpty()) null else safe.toTypedArray()
    }

    private val webViewCallbacks = object : TabWebViewManager.Callbacks {
        override fun getShownTabs(): List<TabState> = shownTabs()

        override fun onTabUpdated(tab: TabState) {
            val shown = shownTabs()
            if (shown.any { it.id == tab.id }) updateEmptyTabVisibility()
            if (shown.firstOrNull()?.id == tab.id) syncAddressBarText()
            refreshTabUi(scrollToActive = false)
            schedulePersistTabs()
        }

        override fun onPageStarted(tab: TabState) {
            if (tab.id == activeTabOrNull()?.id) {
                findInPageBar.onPageStarted()
                revealBars()
            }
        }

        override fun onPageFinished(tab: TabState) {
            if (tab.id == activeTabOrNull()?.id) findInPageBar.onPageFinished()
        }

        override fun onPageVisited(url: String, title: String) {
            historyStore.record(url, title)
        }

        override fun onPageTitleUpdated(url: String, title: String) {
            historyStore.updateTitle(url, title)
        }

        override fun onPageIconReceived(url: String, icon: Bitmap) {
            engineIconStore.onIconReceived(url, icon)
        }

        override fun onProgressChanged(tab: TabState, progress: Int) {
            if (tab.id == activeTabOrNull()?.id) {
                syncProgressBar(tab)
            }
        }

        override fun onCreateWindowTab(opener: TabState): TabState {
            return createNewTab(
                url = "",
                focusAddressBar = false,
                insertAfterActive = true,
                openedByPage = true,
                isPrivate = opener.isPrivate,
            )
        }

        override fun onShowFileChooser(
            callback: ValueCallback<Array<Uri>>,
            params: WebChromeClient.FileChooserParams,
        ): Boolean {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = callback
            val intent = runCatching { params.createIntent() }.getOrElse {
                Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
            }
            if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            return runCatching {
                fileChooserLauncher.launch(intent)
                true
            }.getOrElse {
                pendingFileCallback = null
                false
            }
        }

        override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
            showCustomView(view, callback)
        }

        override fun onHideCustomView() {
            hideCustomView()
        }

        override fun onDownloadRequested(
            tab: TabState,
            url: String,
            userAgent: String,
            contentDisposition: String,
            mimeType: String,
            refererUrl: String?,
            cookie: String?,
            privateProfile: String?,
            size: Long,
        ) {
            if (PdfFiles.isPdfResponse(url, contentDisposition, mimeType)) {
                val request = PdfRequest(
                    url = url,
                    userAgent = userAgent,
                    refererUrl = refererUrl,
                    contentDisposition = contentDisposition,
                    cookie = cookie,
                    privateProfile = privateProfile,
                )
                // A tab opened in the background (#117) must not cover the page being read.
                webViewManager.whenShown(tab.id) {
                    openPdf(request)
                    // Not from within a callback of the WebView this may destroy.
                    mainHandler.post { leaveTabOfFile(tab.id) }
                }
                return
            }
            val start = {
                DownloadHelper.downloadUrl(
                    context = this@MainActivity,
                    url = url,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimeType,
                    refererUrl = refererUrl,
                    explicitCookie = cookie,
                    listed = privateProfile == null,
                )
            }
            if (prefs.confirmDownloads) {
                // A data: URL has neither a name nor a host.
                val isWeb = URLUtil.isNetworkUrl(url)
                downloadConfirmation.ask(
                    fileName = if (isWeb) DownloadHelper.fileNameFor(url, contentDisposition, mimeType) else mimeType,
                    host = if (isWeb) Uri.parse(url).host else null,
                    size = size,
                    start = start,
                )
            } else {
                start()
            }
            // Not from within a callback of the WebView this may destroy.
            mainHandler.post { leaveTabOfFile(tab.id) }
        }

        override fun onPageTouched(tab: TabState, webView: TobiraWebView, event: MotionEvent) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                skipBubble.onTouch(event.rawX, event.rawY)
                if (tab.id == activeTabOrNull()?.id && tabViewOrder.onUsed()) schedulePersistTabs()
            }
            if (!hideBarsOnScroll || tab.id != activeTabOrNull()?.id) return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> barScroll.onDown(event.rawX, event.rawY, webView.scrollY)
                MotionEvent.ACTION_MOVE -> followScroll(barScroll.onMove(event.rawX, event.rawY))
                MotionEvent.ACTION_POINTER_DOWN -> barScroll.onSecondFinger()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> barScroll.onUp()
            }
        }

        override fun onPageScrolled(tab: TabState, webView: TobiraWebView, scrollY: Int) {
            if (!hideBarsOnScroll || tab.id != activeTabOrNull()?.id) return
            if (binding.browserContainer.isSettling) {
                barScroll.onScrollAdjusted(scrollY)
            } else {
                followScroll(barScroll.onScroll(scrollY) { canHideBars(webView.scrollRoom) })
            }
        }

        override fun onPagePartScrolled(tab: TabState, webView: TobiraWebView, scroll: PartScroll) {
            if (!hideBarsOnScroll || tab.id != activeTabOrNull()?.id) return
            if (binding.browserContainer.isSettling) {
                barScroll.onScrollAdjusted(scroll.scrollY, scroll.id)
            } else {
                followScroll(barScroll.onScroll(scroll.scrollY, scroll.id) { canHideBars(scroll.scrollRoom) })
            }
        }

        override fun onVideoSkipped(tab: TabState, seconds: Int) {
            if (shownTabs().any { it.id == tab.id }) skipBubble.show(seconds)
        }

        override fun canPullToRefresh(tab: TabState): Boolean =
            pullToRefresh && tab.url.isNotBlank() && !tabListSheet.isOnScreen() && !isMenuOpen()

        override fun onPulled(webView: TobiraWebView, pulled: Float) = pullIndicator.show(webView, pulled)

        override fun onPullEnded(tab: TabState, reload: Boolean) {
            pullIndicator.hide(reload)
            if (reload) webViewManager.getLiveWebView(tab.id)?.reload()
        }

        override fun onLongPressContextMenu(payload: ContextMenuPayload, touch: HeldTouch?) {
            revealBars()
            contextMenuSheet.show(
                payload = payload,
                touch = touch,
                callbacks = object : ContextMenuSheet.Callbacks {
                    override fun onOpenLinkInNewTab(url: String) {
                        openInNewTab(url, isPrivate = payload.privateProfile != null)
                    }

                    override fun onOpenLinkInBackground(url: String) {
                        openInBackgroundTab(url, isPrivate = payload.privateProfile != null)
                    }

                    override fun onCopyUrl(url: String) {
                        copyToClipboard(url)
                    }

                    override fun onSaveImage(payload: ContextMenuPayload) {
                        val imageUrl = payload.imageUrl ?: return
                        if (BlobDownloadBridge.isBlobUrl(imageUrl)) {
                            activeTabOrNull()?.let { webViewManager.downloadBlob(it.id, imageUrl) }
                            return
                        }
                        DownloadHelper.downloadUrl(
                            context = this@MainActivity,
                            url = imageUrl,
                            userAgent = payload.userAgent,
                            refererUrl = payload.pageUrl,
                            explicitCookie = payload.cookie,
                            listed = payload.privateProfile == null,
                        )
                    }

                    override fun onExtensionItem(item: ExtensionPieItem, payload: ContextMenuPayload) {
                        extensionSessions.forEach { (extension, session) ->
                            if (item in extension.pieItems) session.onPieItem(item, payload)
                        }
                    }
                },
            )
        }

        override fun onExternalScheme(url: String, onFallbackUrl: (String) -> Unit): Boolean {
            when (val link = ExternalNavigator.resolveExternalLink(this@MainActivity, url)) {
                is ExternalNavigator.ExternalLink.App -> showAppRedirectBanner(link)
                is ExternalNavigator.ExternalLink.Fallback -> onFallbackUrl(link.url)
                ExternalNavigator.ExternalLink.Unavailable ->
                    Toast.makeText(this@MainActivity, R.string.toast_no_app_for_link, Toast.LENGTH_SHORT).show()
                ExternalNavigator.ExternalLink.Ignore -> Unit
            }
            return true
        }

        override fun onSearchSelectedText(text: String) {
            // Like a long-pressed link: open next to the current tab and keep this page (#26).
            val url = UrlResolver.buildSearchUrl(text, searchConfig.defaultTemplate)
            openInNewTab(url, isPrivate = activeTabOrNull()?.isPrivate == true)
        }

        override fun onRenderProcessRecovered(tab: TabState) {
            if (tab.id == activeTabOrNull()?.id) {
                syncAddressBarText()
                syncProgressBar(tab)
            }
        }
    }

    private val extensionHost = object : ExtensionHost {
        override val activity: Activity get() = this@MainActivity

        override fun openUrl(url: String) = this@MainActivity.openUrl(url)

        override fun onSuggestionsChanged() {
            if (!isDestroyed && binding.urlInput.hasFocus()) {
                suggestionEngine.setCandidates(buildSuggestionCandidates())
            }
        }
    }

    companion object {
        /** From the media notification (#132). */
        const val ACTION_SHOW_MEDIA_TAB = "io.github.hooh24.tobira.SHOW_MEDIA_TAB"
        private const val RESTORE_BANNER_TIMEOUT_MS = 10_000L
        private const val REDIRECT_BANNER_TIMEOUT_MS = 8_000L
        private const val CLOSED_TAB_BANNER_TIMEOUT_MS = 5_000L
        private const val DUPLICATE_BANNER_TIMEOUT_MS = 8_000L
        private const val TAG = "tobira"
        private const val SCRIM_FADE_MS = 120L
        /** The bar's max is 100 * this, so animation steps look continuous. */
        private const val PROGRESS_SCALE = 10
        private const val PROGRESS_STEP_MS = 300L
        private const val PROGRESS_FINISH_MS = 200L
        private const val PROGRESS_FINISH_DELAY_MS = 300L
        private const val PROGRESS_FADE_OUT_MS = 250L
        private const val SUGGESTION_PREFETCH_DELAY_MS = 2_000L
        private val CLIPBOARD_NEWLINE_RE = Regex("\\s*\\n\\s*")
        private const val URL_INPUT_PADDING_DP = 10
        private const val URL_INPUT_PADDING_WITH_ICON_DP = 2
        /** As many as fit within easy reach around the home button, with the one for the rest. */
        private const val QUICK_ACCESS_MENU_ITEMS = 4
        /** How far a page is scrolled down before the bars go, and a finger moves down to get them back (#138). */
        private const val HIDE_BARS_SCROLL_DP = 32f
        private const val SHOW_BARS_SWIPE_DP = 20f
        /** What a page must have left to scroll without the bars for them to go. */
        private const val HIDE_BARS_MIN_ROOM_DP = 96f
        private const val ADDRESS_BAR_BUTTON_DP = 38
    }
}

/** A tab removed from the strip, with where it sat, for the undo overlay (#22). */
private class ClosedTab(val tab: TabState, val index: Int)
