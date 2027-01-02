package io.github.hooh24.tobira.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.adblock.CosmeticStyle
import io.github.hooh24.tobira.extension.ExtensionSession
import io.github.hooh24.tobira.i18n.AppLanguages
import io.github.hooh24.tobira.media.TabMediaController
import io.github.hooh24.tobira.media.VideoTapScript
import io.github.hooh24.tobira.model.ContextMenuPayload
import io.github.hooh24.tobira.model.PageTitle
import io.github.hooh24.tobira.model.TabState
import io.github.hooh24.tobira.theme.isDarkUi
import io.github.hooh24.tobira.searchfilter.SearchResultFilter
import io.github.hooh24.tobira.storage.TabStateStore
import io.github.hooh24.tobira.ui.HttpAuthDialog
import java.io.ByteArrayInputStream

class TabWebViewManager(
    private val activity: Activity,
    private val container: FrameLayout,
    private val requestFilter: RequestFilter,
    private var nightModeEnabled: Boolean,
    textZoomPercent: Int,
    private val extensions: List<ExtensionSession>,
    private val stateStore: TabStateStore,
    private val thumbnails: TabThumbnails,
    private val sitePermissions: SitePermissionController,
    backgroundPlayback: () -> Boolean,
    /** Double taps on videos (#165). */
    private val videoSkip: () -> Boolean,
    private val callbacks: Callbacks,
) {
    interface Callbacks {
        /** The tabs on the screen: the active one, then the one beside it in a split (#100). */
        fun getShownTabs(): List<TabState>
        fun onTabUpdated(tab: TabState)
        fun onPageStarted(tab: TabState)
        /** Also called for jumps within a page, without [onPageStarted] before it. */
        fun onPageFinished(tab: TabState)
        fun onPageVisited(url: String, title: String)
        fun onPageTitleUpdated(url: String, title: String)
        fun onPageIconReceived(url: String, icon: Bitmap)
        fun onProgressChanged(tab: TabState, progress: Int)
        fun onCreateWindowTab(opener: TabState): TabState
        fun onShowFileChooser(
            callback: ValueCallback<Array<Uri>>,
            params: WebChromeClient.FileChooserParams,
        ): Boolean
        fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback)
        fun onHideCustomView()
        fun onDownloadRequested(
            tab: TabState,
            url: String,
            userAgent: String,
            contentDisposition: String,
            mimeType: String,
            refererUrl: String?,
            /** Null to use the normal tabs' cookies. */
            cookie: String?,
            /** The WebView profile of a private tab (#88), or null. */
            privateProfile: String?,
            /** In bytes; 0 or less if unknown. */
            size: Long,
        )
        /** [touch] is the finger still holding an image; null for plain links. */
        fun onLongPressContextMenu(payload: ContextMenuPayload, touch: HeldTouch?)
        fun onExternalScheme(url: String, onFallbackUrl: (String) -> Unit): Boolean
        fun onRenderProcessRecovered(tab: TabState)
        fun onSearchSelectedText(text: String)
        /** See [WebViewTouchHelper.Watcher]. */
        fun onPageTouched(tab: TabState, webView: TobiraWebView, event: MotionEvent)
        fun onPageScrolled(tab: TabState, webView: TobiraWebView, scrollY: Int)
        fun onPagePartScrolled(tab: TabState, webView: TobiraWebView, scroll: PartScroll)
        /** Double taps skipped a video in the page by that much in all; negative is back (#165). */
        fun onVideoSkipped(tab: TabState, seconds: Int)
        /** See [TobiraWebView.PullListener]. */
        fun canPullToRefresh(tab: TabState): Boolean
        fun onPulled(webView: TobiraWebView, pulled: Float)
        fun onPullEnded(tab: TabState, reload: Boolean)
    }

    /** Pages prefer dark colors; in a dark app they do without night mode too. */
    private var darkPages = nightModeEnabled || activity.isDarkUi

    private val liveWebViews = LinkedHashMap<String, WebView>()

    /** Of the live tabs whose next pages will have [VideoTapScript]. */
    private val videoTapScripts = HashMap<String, ScriptHandler>()

    /** Of the live tabs whose next pages will have [DesktopViewportScript]. */
    private val desktopViewportScripts = HashMap<String, ScriptHandler>()

    /**
     * History of open tabs whose WebView was released, until it is restored or handed to
     * [stateStore] (#94). A tab that is live has no entry.
     */
    private val releasedStates = HashMap<String, Bundle>()
    private val defaultUserAgent: String by lazy { WebSettings.getDefaultUserAgent(activity) }
    private var defaultUserAgentMetadata: UserAgentMetadata? = null
    private var activityResumed: Boolean = false
    private val searchResultFilter = SearchResultFilter.get(activity)
    private val textZoom = TextZoomController(textZoomPercent)

    private val privateSession = PrivateTabSession(
        onStart = { profile -> PrivateProfiles.start(profile, requestFilter) },
        // Also when the activity is going away.
        onEnd = { profile -> PrivateProfiles.end(activity.applicationContext, profile) },
    )

    private val media = TabMediaController(
        context = activity,
        isEnabled = backgroundPlayback,
        host = object : TabMediaController.Host {
            override fun tab(tabId: String): TabState? = liveWebViews[tabId]?.tag as? TabState

            override fun isTabShown(tabId: String): Boolean =
                activityResumed && callbacks.getShownTabs().any { it.id == tabId }

            override fun onMediaTabChanged(previous: String?, current: String?) {
                if (previous != null) {
                    (liveWebViews[previous] as? TobiraWebView)?.let {
                        it.keepsPlaying = false
                        if (!isTabShown(previous)) it.onPause()
                    }
                }
                (liveWebViews[current] as? TobiraWebView)?.keepsPlaying = true
            }
        },
    )

    /** The tab the media notification is for (#132), or null. */
    val mediaTabId: String? get() = media.mediaTabId

    init {
        PrivateProfiles.deleteLeftovers()
        sitePermissions.tabShown = { tabId ->
            activityResumed && callbacks.getShownTabs().any { it.id == tabId } &&
                liveWebViews[tabId]?.visibility == View.VISIBLE
        }
    }

    fun getLiveWebView(tabId: String): WebView? = liveWebViews[tabId]

    /** Shows [tab], the active one, along with the tab beside it if it is in a split (#100). */
    fun showTab(tab: TabState, autoLoadUrl: Boolean = true): WebView {
        val shownTabs = callbacks.getShownTabs()
        val beside = if (shownTabs.firstOrNull()?.id == tab.id) shownTabs.getOrNull(1) else null
        for ((id, wv) in liveWebViews) {
            if (id != tab.id && id != beside?.id) {
                if (wv.visibility != View.GONE) {
                    captureThumbnail(id)
                    wv.visibility = View.GONE
                }
                if (!media.onTabLeft(id)) wv.onPause()
            }
        }

        if (beside != null) bringUp(beside, autoLoadUrl = true)
        val webView = bringUp(tab, autoLoadUrl)
        evictIfNeeded(listOfNotNull(tab.id, beside?.id))
        sitePermissions.onShownTabChanged()
        return webView
    }

    private fun bringUp(tab: TabState, autoLoadUrl: Boolean): WebView {
        tab.lastAccessedAt = System.currentTimeMillis()
        val existed = liveWebViews.containsKey(tab.id)
        val webView = ensureWebView(tab, autoLoadUrl = autoLoadUrl && !existed)
        if (webView.visibility != View.VISIBLE) {
            (webView as? TobiraWebView)?.onBroughtToFront()
            webView.settings.mediaPlaybackRequiresUserGesture = false
            webView.visibility = View.VISIBLE
        }
        if (activityResumed) {
            webView.onResume()
        }
        return webView
    }

    /** Loads [tab], a new one, without showing it (#117). What is on the screen stays as it is. */
    fun loadInBackground(tab: TabState) {
        val webView = ensureWebView(tab, autoLoadUrl = false)
        // Hidden views are left out of layout, and the page would see a window of 0 x 0.
        webView.measure(
            View.MeasureSpec.makeMeasureSpec(container.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(container.height, View.MeasureSpec.EXACTLY),
        )
        webView.layout(0, 0, container.width, container.height)
        // No sound from a page nobody has seen; bringUp lifts this.
        webView.settings.mediaPlaybackRequiresUserGesture = true
        // As for any hidden tab; loading and scripts go on.
        webView.onPause()
        webView.loadUrl(tab.url)
        evictIfNeeded(callbacks.getShownTabs().map { it.id })
    }

    /** Runs [action] now, or once the tab comes to the front if it was only loaded in the background. */
    fun whenShown(tabId: String, action: () -> Unit) {
        val webView = liveWebViews[tabId] as? TobiraWebView
        if (webView != null) webView.whenShown(action) else action()
    }

    fun loadUrl(tab: TabState, url: String) {
        tab.url = url
        tab.lastAccessedAt = System.currentTimeMillis()
        val webView = showTab(tab, autoLoadUrl = false)
        // Still showing the previous page, which must not become the new URL's picture.
        (webView as? TobiraWebView)?.pageDrawn = false
        webView.loadUrl(url)
    }

    /**
     * Takes a picture of the tab's page for the tab list (#103). Only a tab on the screen can be drawn,
     * so this happens when it is left, when the list opens and when the app is left. Without a page
     * on the screen yet, the tab keeps the picture it had.
     */
    fun captureThumbnail(tabId: String) {
        val webView = liveWebViews[tabId] as? TobiraWebView ?: return
        val tab = webView.tag as? TabState ?: return
        if (tab.url.isBlank() || !webView.pageDrawn) return
        // Passing through quickly: the screen may still show the tab before it.
        if (SystemClock.uptimeMillis() - webView.shownAt < THUMBNAIL_MIN_SHOWN_MS) return
        thumbnails.capture(tab.id, tab.url, webView, persist = !tab.isPrivate)
    }

    /**
     * Shows the new tab page in [tab] (home button, #35) as a history entry of its own, so back
     * returns to the page that was open.
     */
    fun loadHome(tab: TabState) {
        tab.url = ""
        tab.title = ""
        tab.favicon = null
        tab.openedByPage = false
        tab.lastAccessedAt = System.currentTimeMillis()
        val webView = showTab(tab, autoLoadUrl = false)
        webView.loadUrl(HOME_PAGE_URL)
    }

    /**
     * Returns the tab's WebView, creating it if needed. A new one gets the tab's saved history back
     * (#94), and loads the tab's URL only if that history is missing or behind the tab. With
     * [autoLoadUrl] off the caller loads a page itself, on top of whatever history there is.
     */
    fun ensureWebView(tab: TabState, autoLoadUrl: Boolean = true): WebView {
        liveWebViews[tab.id]?.let { existing ->
            tab.lastAccessedAt = System.currentTimeMillis()
            return existing
        }

        val webView = createConfiguredWebView(tab)
        webView.visibility = View.GONE
        // Below the new tab page, which is in there too.
        container.addView(
            webView,
            0,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        liveWebViews[tab.id] = webView
        tab.lastAccessedAt = System.currentTimeMillis()

        val restoredUrl = restoreHistory(tab.id, webView)
        val urlToLoad = if (restoredUrl != null) {
            urlToLoadAfterRestore(restoredUrl, tab.url)
        } else {
            tab.url.takeIf { it.isNotBlank() }
        }
        if (autoLoadUrl && urlToLoad != null) {
            webView.loadUrl(urlToLoad)
        }
        return webView
    }

    /** For a tab that is gone for good: drops its WebView, its saved history and its picture. */
    fun destroyTabWebView(tabId: String) {
        liveWebViews.remove(tabId)?.let { disposeWebView(it) }
        releasedStates.remove(tabId)
        stateStore.delete(tabId)
        thumbnails.delete(tabId)
        privateSession.leave(tabId)
    }

    /** Hides and silences a tab that was closed but may be brought back (#22). */
    fun suspendTab(tabId: String) {
        val webView = liveWebViews[tabId] ?: return
        media.stopTab(tabId)
        webView.visibility = View.GONE
        webView.onPause()
    }

    /** Writes the history of [tabs] to disk; a tab not opened since the last start keeps its file. */
    fun persistHistory(tabs: List<TabState>) {
        for (tab in tabs) {
            if (tab.isPrivate) continue
            val state = liveWebViews[tab.id]?.let { captureHistory(it) } ?: releasedStates[tab.id]
            val bytes = state?.getByteArray(WEBVIEW_STATE_KEY) ?: continue
            if (stateStore.save(tab.id, bytes)) releasedStates.remove(tab.id)
        }
    }

    /** Drops the WebView of a tab that stays open, keeping its history for [ensureWebView] (#94). */
    private fun releaseWebView(tabId: String) {
        val webView = liveWebViews.remove(tabId) ?: return
        captureHistory(webView)?.let { releasedStates[tabId] = it }
        disposeWebView(webView)
    }

    /** Null when nothing has been loaded yet, or WebView cannot tell. */
    private fun captureHistory(webView: WebView): Bundle? {
        val state = Bundle()
        val saved = runCatching { webView.saveState(state) }.getOrNull()
        return state.takeIf { saved != null }
    }

    /**
     * Gives a new [webView] the tab's saved history, which also loads its current page. Returns that
     * page's URL, or null if there is no history or this WebView version does not accept it.
     */
    private fun restoreHistory(tabId: String, webView: WebView): String? {
        val state = releasedStates.remove(tabId)
            ?: stateStore.load(tabId)?.let { bytes ->
                Bundle().apply { putByteArray(WEBVIEW_STATE_KEY, bytes) }
            }
            ?: return null
        return runCatching { webView.restoreState(state)?.currentItem?.url }.getOrNull()
    }

    /**
     * The address of the page the tab shows, as opposed to one it only tried to open. Null if it
     * shows none, like a tab opened for a link that turned out to be a file.
     */
    fun shownPageUrl(tabId: String): String? =
        liveWebViews[tabId]?.copyBackForwardList()?.currentItem?.url
            ?.takeIf { it.isNotBlank() && it != "about:blank" }

    /** Saves a blob: URL found in the tab's page, which is the only place it can be read (#92). */
    fun downloadBlob(tabId: String, blobUrl: String) {
        (liveWebViews[tabId] as? TobiraWebView)?.blobDownloads?.download(blobUrl)
    }

    fun setDesktopMode(tab: TabState, enabled: Boolean) {
        tab.desktopMode = enabled
        val webView = liveWebViews[tab.id] ?: return
        applyDesktopSettings(webView, tab.id, enabled)
        val reloadUrl = webView.url?.takeIf { it.isNotBlank() && it != HOME_PAGE_URL }
            ?: tab.url.takeIf { it.isNotBlank() }
        if (reloadUrl != null) {
            (webView as? TobiraWebView)?.pageDrawn = false
            webView.loadUrl(reloadUrl)
        }
    }

    /** Also to be called after the app itself went from light to dark or back (#148). */
    fun setNightMode(enabled: Boolean, activeTab: TabState?) {
        val dark = enabled || activity.isDarkUi
        if (nightModeEnabled == enabled && darkPages == dark) return
        nightModeEnabled = enabled
        darkPages = dark

        // Destroy all live WebViews so uiMode (prefers-color-scheme) and algorithmic darkening
        // cleanly re-initialize without CSS hacks or double inversion.
        val ids = liveWebViews.keys.toList()
        for (id in ids) {
            releaseWebView(id)
        }
        if (activeTab != null) {
            showTab(activeTab)
        }
    }

    fun setTextZoom(percent: Int) {
        if (textZoom.setPercent(percent)) liveWebViews.values.forEach { textZoom.apply(it.settings) }
    }

    fun onLanguageChanged() = media.onLanguageChanged()

    fun onSettingsChanged() {
        media.onSettingsChanged()
        for ((id, webView) in liveWebViews) placeVideoTapScript(webView, id)
    }

    fun onActivityResume() {
        activityResumed = true
        onSettingsChanged()
        for (tab in callbacks.getShownTabs()) liveWebViews[tab.id]?.onResume()
        sitePermissions.onShownTabChanged()
    }

    fun onActivityPause() {
        activityResumed = false
        for (tab in callbacks.getShownTabs()) {
            if (!media.onTabLeft(tab.id)) liveWebViews[tab.id]?.onPause()
        }
        CookieManager.getInstance().flush()
    }

    fun destroyAll() {
        sitePermissions.close()
        media.close()
        val views = liveWebViews.values.toList()
        liveWebViews.clear()
        for (wv in views) {
            disposeWebView(wv)
        }
        privateSession.end()
    }

    private fun canWatchPages(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    /** Has to come before [webView] loads anything. */
    private fun watchVideoTaps(webView: TobiraWebView, tab: TabState) {
        if (!canWatchPages()) return
        WebViewCompat.addWebMessageListener(webView, VideoTapScript.JS_NAME, setOf("*")) { _, message, _, _, _ ->
            if (message.type != WebMessageCompat.TYPE_STRING) return@addWebMessageListener
            VideoTapScript.parse(message.data)?.let { callbacks.onVideoSkipped(tab, it) }
        }
        placeVideoTapScript(webView, tab.id)
    }

    /** Pages already open stay as they are. */
    private fun placeVideoTapScript(webView: WebView, tabId: String) {
        if (!canWatchPages()) return
        if (!videoSkip()) {
            videoTapScripts.remove(tabId)?.remove()
        } else if (tabId !in videoTapScripts) {
            videoTapScripts[tabId] = WebViewCompat.addDocumentStartJavaScript(webView, VideoTapScript.SOURCE, setOf("*"))
        }
    }

    private fun watchPulls(webView: TobiraWebView, tab: TabState) {
        webView.pullListener = object : TobiraWebView.PullListener {
            override fun canPull(): Boolean = callbacks.canPullToRefresh(tab)
            override fun onPulled(pulled: Float) = callbacks.onPulled(webView, pulled)
            override fun onPullEnded(reload: Boolean) = callbacks.onPullEnded(tab, reload)
        }
    }

    /** Has to come before [webView] loads anything. */
    private fun watchPartScrolls(webView: TobiraWebView, tab: TabState) {
        if (!canWatchPages()) return
        val everywhere = setOf("*")
        WebViewCompat.addWebMessageListener(webView, PartScroll.JS_NAME, everywhere) { _, message, _, _, _ ->
            if (message.type != WebMessageCompat.TYPE_STRING) return@addWebMessageListener
            // WebView takes a part that fills the whole window for the page itself, and has told already.
            if (SystemClock.uptimeMillis() - webView.pageScrolledAt < PAGE_SCROLLING_MS) return@addWebMessageListener
            val scroll = PartScroll.parse(message.data) ?: return@addWebMessageListener
            if (scroll.isMainPartOf(webView.height)) callbacks.onPagePartScrolled(tab, webView, scroll)
        }
        WebViewCompat.addDocumentStartJavaScript(webView, PartScroll.SOURCE, everywhere)
    }

    private fun evictIfNeeded(shownTabIds: List<String>) {
        val lastAccessedMap = HashMap<String, Long>(liveWebViews.size)
        for ((id, wv) in liveWebViews) {
            val tagTab = wv.tag as? TabState
            lastAccessedMap[id] = tagTab?.lastAccessedAt ?: 0L
        }
        val toEvict = selectEvictionTargets(
            liveIds = liveWebViews.keys,
            lastAccessed = lastAccessedMap,
            // One that plays in the background must not be cut off either.
            shownIds = shownTabIds + listOfNotNull(mediaTabId),
            maxLive = MAX_LIVE_WEBVIEWS,
        )
        for (id in toEvict) {
            releaseWebView(id)
        }
    }

    private fun disposeWebView(webView: WebView) {
        (webView.tag as? TabState)?.let {
            sitePermissions.endPage(it.id)
            media.forgetTab(it.id)
            videoTapScripts.remove(it.id)
            desktopViewportScripts.remove(it.id)
        }
        webView.stopLoading()
        webView.onPause()
        webView.setOnLongClickListener(null)
        webView.setDownloadListener(null)
        (webView as? TobiraWebView)?.blobDownloads?.dispose()
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        container.removeView(webView)
        webView.removeAllViews()
        webView.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(tab: TabState): WebView {
        val webViewContext = createWebViewContext(darkPages)
        val privateProfile = if (tab.isPrivate) privateSession.join(tab.id) else null
        val webView = TobiraWebView(webViewContext, privateProfile).apply {
            tag = tab
            onSearchSelection = { text -> callbacks.onSearchSelectedText(text) }
            setBackgroundColor(webViewContext.getColor(R.color.bg_canvas))
            isFocusable = true
            isFocusableInTouchMode = true
            // Keep default importantForAutofill (AUTO) so Bitwarden receives webDomain from WebView.
        }

        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.allowFileAccess = false
        settings.allowContentAccess = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.safeBrowsingEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false

        textZoom.init(settings)
        applyDesktopSettings(webView, tab.id, tab.desktopMode)
        applyNightModeSettings(settings, nightModeEnabled)
        BackForwardCache.enable(webView)

        val cookieManager = PrivateProfiles.cookieManager(privateProfile)
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        val client = TobiraWebViewClient(tab)
        webView.webViewClient = client
        webView.webChromeClient = TobiraWebChromeClient(tab, client)
        media.attach(webView, tab.id) { client.pageUrlSnapshot }
        watchPartScrolls(webView, tab)
        watchVideoTaps(webView, tab)
        watchPulls(webView, tab)

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
            if (BlobDownloadBridge.isBlobUrl(url)) {
                webView.blobDownloads.download(url, contentDisposition, mimeType)
                return@setDownloadListener
            }
            callbacks.onDownloadRequested(
                tab = tab,
                url = url,
                userAgent = userAgent,
                contentDisposition = contentDisposition,
                mimeType = mimeType,
                refererUrl = client.pageUrlSnapshot ?: tab.url.takeIf { it.isNotBlank() },
                cookie = privateProfile?.let { PrivateProfiles.cookieFor(url, it) },
                privateProfile = privateProfile,
                size = contentLength,
            )
        }

        attachLongPressListener(webView, tab, client)

        return webView
    }

    private fun createWebViewContext(dark: Boolean): Context {
        val overrideConfig = Configuration(activity.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return object : ContextThemeWrapper(activity, R.style.Theme_Tobira) {
            // The override holds the languages of now, and the page may outlive them (#90).
            override fun getResources(): Resources = AppLanguages.follow(super.getResources(), activity.resources)
        }.apply {
            applyOverrideConfiguration(overrideConfig)
        }
    }

    private fun applyDesktopSettings(webView: WebView, tabId: String, desktopMode: Boolean) {
        val settings = webView.settings
        settings.userAgentString = if (desktopMode) {
            UserAgentHelper.buildDesktopUserAgent(defaultUserAgent)
        } else {
            defaultUserAgent
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            val baseMetadata = defaultUserAgentMetadata
                ?: WebSettingsCompat.getUserAgentMetadata(settings).also { defaultUserAgentMetadata = it }
            val targetMetadata = if (desktopMode) {
                UserAgentHelper.buildDesktopUserAgentMetadata(baseMetadata)
            } else {
                baseMetadata
            }
            WebSettingsCompat.setUserAgentMetadata(settings, targetMetadata)
        }
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = desktopMode
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        placeDesktopViewportScript(webView, tabId, desktopMode)
    }

    private fun placeDesktopViewportScript(webView: WebView, tabId: String, desktopMode: Boolean) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        if (!desktopMode) {
            desktopViewportScripts.remove(tabId)?.remove()
        } else if (tabId !in desktopViewportScripts) {
            desktopViewportScripts[tabId] =
                WebViewCompat.addDocumentStartJavaScript(webView, DesktopViewportScript.SOURCE, setOf("*"))
        }
    }

    private fun applyNightModeSettings(settings: WebSettings, enabled: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, enabled)
        }
    }

    private fun attachLongPressListener(
        webView: TobiraWebView,
        tab: TabState,
        client: TobiraWebViewClient,
    ) {
        val touchHelper = WebViewTouchHelper(
            webView,
            object : WebViewTouchHelper.Watcher {
                override fun onTouch(event: MotionEvent) = callbacks.onPageTouched(tab, webView, event)
                override fun onScrolled(scrollY: Int) {
                    webView.pageScrolledAt = SystemClock.uptimeMillis()
                    callbacks.onPageScrolled(tab, webView, scrollY)
                }
            },
        )
        touchHelper.attach()

        val handler = Handler(Looper.getMainLooper()) { msg ->
            if (liveWebViews[tab.id] !== webView) return@Handler true
            val touch = msg.obj as? HeldTouch
            val data = msg.data
            val hrefUrl = data.getString("url")?.takeIf { it.isNotBlank() }
            val srcUrl = data.getString("src")?.takeIf { it.isNotBlank() }
            // WebView puts the link's text under "title".
            val linkText = data.getString("title")?.trim()?.takeIf { it.isNotBlank() }
            val fallbackExtra = data.getString(EXTRA_HIT_FALLBACK)?.takeIf { it.isNotBlank() }
            val hitType = data.getInt(EXTRA_HIT_TYPE, WebView.HitTestResult.UNKNOWN_TYPE)

            val resolvedImage = when {
                srcUrl != null -> srcUrl
                hitType == WebView.HitTestResult.IMAGE_TYPE ||
                    hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> fallbackExtra
                else -> null
            }
            val resolvedLink = when {
                hrefUrl != null -> hrefUrl
                hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE -> fallbackExtra
                else -> null
            }

            val pageUrl = client.pageUrlSnapshot ?: tab.url.takeIf { it.isNotBlank() }
            val cookieTarget = resolvedImage ?: resolvedLink ?: pageUrl
            val privateProfile = PrivateProfiles.of(webView)
            val cookie = cookieTarget?.let { PrivateProfiles.cookieFor(it, privateProfile) }
            val payload = ContextMenuPayload(
                imageUrl = resolvedImage,
                linkUrl = resolvedLink,
                pageUrl = pageUrl,
                cookie = cookie,
                userAgent = webView.settings.userAgentString,
                pageTitle = PageTitle.clean(webView.title).takeIf { it.isNotEmpty() } ?: tab.title.takeIf { it.isNotBlank() },
                linkText = linkText?.takeIf { resolvedLink != null },
                privateProfile = privateProfile,
            )
            if (payload.hasActionableTarget) {
                callbacks.onLongPressContextMenu(payload, touch)
            }
            true
        }

        webView.setOnLongClickListener {
            touchHelper.onLongPress()
            val hit = webView.hitTestResult
            val type = hit.type
            val isTarget = type == WebView.HitTestResult.IMAGE_TYPE ||
                type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
                type == WebView.HitTestResult.SRC_ANCHOR_TYPE
            if (!isTarget) {
                return@setOnLongClickListener false
            }

            // Images (#44) and links (#60) open a pie menu driven by this same finger, so the page
            // must not see it.
            val touch = touchHelper.capture()
            val message = handler.obtainMessage().apply {
                obj = touch
                data.putString(EXTRA_HIT_FALLBACK, hit.extra)
                data.putInt(EXTRA_HIT_TYPE, type)
            }
            webView.requestFocusNodeHref(message)
            true
        }
    }

    private inner class TobiraWebViewClient(
        private val tab: TabState,
    ) : WebViewClient() {

        @Volatile
        var pageUrlSnapshot: String? = tab.url.takeIf { it.isNotBlank() }

        /** The current page has given a real title; until then the tab may hold the previous page's. */
        private var titleReceived = false

        /** Counts page starts; [finishedLoad] is the last one that [onPageFinished] was called for. */
        private var pageLoad = 0
        private var finishedLoad = 0

        /**
         * Takes over the page's title. A junk one like "false" (#80) keeps the title the page had
         * before, or clears the tab's so its URL shows. Returns the title if it is a real one.
         */
        fun applyTitle(raw: String?): String? {
            if (raw.isNullOrBlank() || tab.url.isBlank()) return null
            val title = PageTitle.clean(raw)
            if (title.isEmpty()) {
                if (!titleReceived) tab.title = ""
                return null
            }
            titleReceived = true
            tab.title = title
            return title
        }

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean {
            val uri = request.url ?: return false
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme == "http" || scheme == "https" || scheme == "about" || scheme == "data" || scheme == "blob") {
                return false
            }
            if (!request.isForMainFrame) {
                return true
            }
            val open = { callbacks.onExternalScheme(uri.toString()) { fallbackUrl -> view.loadUrl(fallbackUrl) } }
            if (view is TobiraWebView && view.neverShown) {
                view.whenShown { open() }
                return true
            }
            return open()
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse? {
            // Runs on a background thread: never invoke WebView methods here.
            return if (requestFilter.shouldBlock(pageUrlSnapshot, request)) {
                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            } else {
                null
            }
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            pageLoad++
            sitePermissions.endPage(tab.id)
            media.forgetTab(tab.id)
            applyMainFrameUrl(url)
            titleReceived = false
            (view as? TobiraWebView)?.pageDrawn = false
            if (favicon != null && tab.url.isNotBlank()) {
                tab.favicon = favicon
            }
            if (!tab.isPrivate) extensions.forEach { it.onPageStarted(view) }
            tab.isLoading = true
            tab.progress = 10
            callbacks.onTabUpdated(tab)
            callbacks.onProgressChanged(tab, 10)
            callbacks.onPageStarted(tab)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            if (!url.isNullOrBlank()) {
                applyMainFrameUrl(url)
                media.onTabUpdated(tab.id)
                callbacks.onTabUpdated(tab)
                if (!isReload && tab.url.isNotBlank() && !tab.isPrivate) {
                    callbacks.onPageVisited(url, PageTitle.clean(view.title).ifEmpty { tab.title })
                }
            }
        }

        /** Early enough that ad slots are hidden before they are noticed (#91). */
        override fun onPageCommitVisible(view: WebView, url: String?) {
            (view as? TobiraWebView)?.pageDrawn = true
            if (tab.desktopMode) view.evaluateJavascript(DesktopViewportScript.SOURCE, null)
            finishIfRestored(view, url)
            val css = requestFilter.cosmeticCss(url) ?: return
            CosmeticStyle.apply(view, url ?: return, css)
        }

        /**
         * WebView starts and commits a page it brings back from the back/forward cache (#118), but
         * never finishes it. Such a page still has the mark of the first time it finished.
         */
        private fun finishIfRestored(view: WebView, url: String?) {
            val load = pageLoad
            if (finishedLoad == load) return
            view.evaluateJavascript(IS_FINISHED_JS) { finished ->
                if (finished == "true" && load == pageLoad && finishedLoad != load && liveWebViews[tab.id] === view) {
                    onPageFinished(view, url)
                }
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            finishedLoad = pageLoad
            view.evaluateJavascript(MARK_FINISHED_JS, null)
            if (tab.desktopMode) view.evaluateJavascript(DesktopViewportScript.SOURCE, null)
            applyMainFrameUrl(url)
            (view as? TobiraWebView)?.pageDrawn = true
            applyTitle(view.title)
            tab.isLoading = false
            tab.progress = 100
            callbacks.onTabUpdated(tab)
            callbacks.onProgressChanged(tab, 100)
            callbacks.onPageFinished(tab)
            val finalUrl = tab.url.takeIf { it.isNotBlank() }
            if (finalUrl != null && !tab.isPrivate) {
                callbacks.onPageVisited(finalUrl, tab.title)
            }
            if (!tab.isPrivate) extensions.forEach { it.onPageFinished(view, finalUrl) }
            searchResultFilter.onPageFinished(view, finalUrl)
            // Again, in case the page dropped the style or the lists weren't loaded at commit.
            if (finalUrl != null) {
                requestFilter.cosmeticCss(finalUrl)?.let { CosmeticStyle.ensure(view, finalUrl, it) }
            }
        }

        /**
         * Records the main frame's [url] on the tab. about:blank is the home page (#35): the tab
         * keeps a blank URL so the new tab page shows, and back returns to the page before it.
         */
        private fun applyMainFrameUrl(url: String?) {
            if (url.isNullOrBlank()) return
            if (url == HOME_PAGE_URL) {
                tab.url = ""
                tab.title = ""
                tab.favicon = null
                return
            }
            pageUrlSnapshot = url
            tab.url = url
        }

        override fun onReceivedHttpAuthRequest(
            view: WebView,
            handler: HttpAuthHandler,
            host: String,
            realm: String?,
        ) {
            val ask = { HttpAuthDialog.show(activity, host, realm, handler) }
            if (view is TobiraWebView) view.whenShown(ask) else ask()
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail,
        ): Boolean {
            if (liveWebViews[tab.id] === view) {
                releaseWebView(tab.id)
                val shownTabs = callbacks.getShownTabs()
                if (shownTabs.any { it.id == tab.id }) showTab(shownTabs.first())
                callbacks.onRenderProcessRecovered(tab)
            }
            return true
        }
    }

    private inner class TobiraWebChromeClient(
        private val tab: TabState,
        private val client: TobiraWebViewClient,
    ) : WebChromeClient() {

        override fun onProgressChanged(view: WebView, newProgress: Int) {
            tab.progress = newProgress
            tab.isLoading = newProgress in 1..99
            callbacks.onProgressChanged(tab, newProgress)
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            if (title.isNullOrBlank() || tab.url.isBlank()) return
            val applied = client.applyTitle(title)
            media.onTabUpdated(tab.id)
            callbacks.onTabUpdated(tab)
            if (applied != null && !tab.isPrivate) callbacks.onPageTitleUpdated(tab.url, applied)
        }

        override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
            if (icon != null && tab.url.isNotBlank()) {
                tab.favicon = icon
                callbacks.onTabUpdated(tab)
                // tab.url may already be the next page's; the snapshot changes only once it starts.
                if (!tab.isPrivate) client.pageUrlSnapshot?.let { callbacks.onPageIconReceived(it, icon) }
            }
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?,
        ): Boolean {
            // Ignore script-driven popups and tabs that have never been on screen.
            if (!isUserGesture || isNeverShown(view)) return false
            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
            val newTab = callbacks.onCreateWindowTab(opener = tab)
            val newWebView = showTab(newTab, autoLoadUrl = false)
            transport.webView = newWebView
            resultMsg.sendToTarget()
            return true
        }

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean {
            return callbacks.onShowFileChooser(filePathCallback, fileChooserParams)
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            sitePermissions.onPermissionRequest(tab.id, request, remember = !tab.isPrivate)
        }

        override fun onPermissionRequestCanceled(request: PermissionRequest) {
            sitePermissions.onPermissionRequestCanceled(request)
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String?,
            callback: GeolocationPermissions.Callback,
        ) {
            sitePermissions.onGeolocationRequest(tab.id, origin, callback, remember = !tab.isPrivate)
        }

        override fun onGeolocationPermissionsHidePrompt() {
            sitePermissions.onGeolocationCanceled(tab.id)
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            callbacks.onShowCustomView(view, callback)
        }

        override fun onHideCustomView() {
            callbacks.onHideCustomView()
        }

        private fun isNeverShown(view: WebView) = (view as? TobiraWebView)?.neverShown == true

        /**
         * A dialog of a page not looked at yet would cover the one on the screen. It cannot wait
         * either: the script stands still until the answer, and pages share one renderer.
         */
        private fun cancelIfUnavailable(view: WebView, result: JsResult): Boolean {
            if (!isNeverShown(view) && !activity.isFinishing && !activity.isDestroyed) return false
            result.cancel()
            return true
        }

        private fun showJsDialog(
            view: WebView,
            url: String?,
            message: String?,
            result: JsResult,
            configure: MaterialAlertDialogBuilder.(markHandled: () -> Unit) -> Unit,
        ): Boolean {
            if (cancelIfUnavailable(view, result)) return true
            var handled = false
            val markHandled = { handled = true }
            MaterialAlertDialogBuilder(activity)
                .setTitle(UrlResolver.extractHost(url).ifBlank { activity.getString(R.string.app_name) })
                .setMessage(message.orEmpty())
                .apply { configure(markHandled) }
                .setOnDismissListener {
                    if (!handled) result.cancel()
                }
                .show()
            return true
        }

        override fun onJsAlert(
            view: WebView,
            url: String?,
            message: String?,
            result: JsResult,
        ): Boolean = showJsDialog(view, url, message, result) { markHandled ->
            setPositiveButton(R.string.action_ok) { _, _ ->
                markHandled()
                result.confirm()
            }
        }

        override fun onJsConfirm(
            view: WebView,
            url: String?,
            message: String?,
            result: JsResult,
        ): Boolean = showJsDialog(view, url, message, result) { markHandled ->
            setPositiveButton(R.string.action_ok) { _, _ ->
                markHandled()
                result.confirm()
            }
            setNegativeButton(R.string.action_cancel) { _, _ ->
                markHandled()
                result.cancel()
            }
        }

        override fun onJsPrompt(
            view: WebView,
            url: String?,
            message: String?,
            defaultValue: String?,
            result: JsPromptResult,
        ): Boolean = showJsDialog(view, url, message, result) { markHandled ->
            val editText = EditText(activity).apply {
                setText(defaultValue.orEmpty())
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                setTextColor(activity.getColor(R.color.text_primary))
            }
            setView(editText)
            setPositiveButton(R.string.action_ok) { _, _ ->
                markHandled()
                result.confirm(editText.text?.toString().orEmpty())
            }
            setNegativeButton(R.string.action_cancel) { _, _ ->
                markHandled()
                result.cancel()
            }
        }
    }

    companion object {
        const val MAX_LIVE_WEBVIEWS = 8
        /** Loaded for the home button (#35); shown as the new tab page, never as a URL. */
        private const val HOME_PAGE_URL = "about:blank"
        /** Left out while loading, as the call may come late and reach the page after it. */
        private const val MARK_FINISHED_JS =
            "if (document.readyState === 'complete') window.__tobiraFinished = true; undefined"
        private const val IS_FINISHED_JS = "window.__tobiraFinished === true"

        /** Where Chromium's WebView puts its state in the [WebView.saveState] bundle. */
        private const val WEBVIEW_STATE_KEY = "WEBVIEW_CHROMIUM_STATE"
        private const val EXTRA_HIT_FALLBACK = "tobira_hit_fallback"
        private const val EXTRA_HIT_TYPE = "tobira_hit_type"
        private const val THUMBNAIL_MIN_SHOWN_MS = 300L

        /** Scrolling reports every frame; leaves room for slow ones. */
        private const val PAGE_SCROLLING_MS = 150L

        /**
         * What a tab still has to load after its history came back at [restoredUrl], or null if that
         * is the page it was on. They differ when the history was saved before the tab's last
         * navigation was done; loading [tabUrl] then adds it on top, so back still works (#94).
         */
        fun urlToLoadAfterRestore(restoredUrl: String, tabUrl: String): String? {
            val expected = tabUrl.ifBlank { HOME_PAGE_URL }
            return expected.takeIf { it.trimEnd('/') != restoredUrl.trimEnd('/') }
        }

        /**
         * Returns the IDs of tabs not on the screen to evict so the live WebView count stays within [maxLive].
         */
        fun selectEvictionTargets(
            liveIds: Collection<String>,
            lastAccessed: Map<String, Long>,
            shownIds: Collection<String>,
            maxLive: Int = MAX_LIVE_WEBVIEWS,
        ): List<String> {
            val overflow = liveIds.size - maxLive
            if (overflow <= 0) return emptyList()
            return liveIds
                .asSequence()
                .filter { it !in shownIds }
                .sortedBy { lastAccessed[it] ?: 0L }
                .take(overflow)
                .toList()
        }
    }
}
