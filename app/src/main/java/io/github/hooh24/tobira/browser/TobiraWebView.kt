package io.github.hooh24.tobira.browser

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.WebView
import android.widget.Toast
import androidx.webkit.WebViewCompat
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.ui.PullGesture

/**
 * WebView that adds a "検索" item to the text selection toolbar (#26).
 * [onSearchSelection] receives the selected text, already trimmed and non-empty.
 */
class TobiraWebView(
    context: Context,
    /** The profile of a private tab (#88), or null to share the normal tabs' one. */
    val privateProfile: String? = null,
) : WebView(context) {

    init {
        // Has to come before anything else is done with the WebView, so keep this first.
        if (privateProfile != null) WebViewCompat.setProfile(this, privateProfile)
    }

    var onSearchSelection: ((String) -> Unit)? = null

    /** The tab's current page has been drawn, not just started; see [TabWebViewManager.captureThumbnail]. */
    var pageDrawn = false

    /** Uptime when this WebView last came to the front. */
    var shownAt = 0L
        private set

    /** Loading in a tab opened in the background (#117) that has not been looked at yet. */
    val neverShown: Boolean get() = shownAt == 0L

    private val untilShown = mutableListOf<() -> Unit>()

    /** Runs [action], which asks the user something, now or once this page first comes to the front. */
    fun whenShown(action: () -> Unit) {
        if (neverShown) untilShown += action else action()
    }

    fun onBroughtToFront() {
        shownAt = SystemClock.uptimeMillis()
        if (untilShown.isEmpty()) return
        val actions = untilShown.toList()
        untilShown.clear()
        // After the tab switch that is going on.
        post { actions.forEach { it() } }
    }

    /** Saves blob: URLs of this page (#92); script interfaces must be there before the page loads. */
    val blobDownloads = BlobDownloadBridge(this).also {
        addJavascriptInterface(it, BlobDownloadBridge.JS_NAME)
    }

    /** How far the page can be scrolled from its top to its end, in pixels. */
    val scrollRoom: Int get() = computeVerticalScrollRange() - computeVerticalScrollExtent()

    /** Uptime when the page itself last scrolled. */
    var pageScrolledAt = 0L

    /** Pulling the page down past its top (#166). */
    interface PullListener {
        fun canPull(): Boolean

        /** As from [PullGesture.onMove]. */
        fun onPulled(pulled: Float)
        fun onPullEnded(reload: Boolean)
    }

    var pullListener: PullListener? = null

    private val pull = PullGesture(
        slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat(),
        threshold = PULL_DP * resources.displayMetrics.density,
    )

    /** WebView calls this for what is left of a drag that nothing on the page scrolled by. */
    override fun overScrollBy(
        deltaX: Int,
        deltaY: Int,
        scrollX: Int,
        scrollY: Int,
        scrollRangeX: Int,
        scrollRangeY: Int,
        maxOverScrollX: Int,
        maxOverScrollY: Int,
        isTouchEvent: Boolean,
    ): Boolean {
        if (deltaY < 0 && scrollY <= 0) pull.onOverscrolledTop()
        return super.overScrollBy(
            deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY, maxOverScrollX, maxOverScrollY, isTouchEvent,
        )
    }

    /** On the screen: the view itself may move meanwhile. */
    private fun followPull(event: MotionEvent) {
        val listener = pullListener ?: return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pull.onDown(event.rawX, event.rawY)
                if (scrollY > 0 || !listener.canPull()) pull.cancel()
            }
            MotionEvent.ACTION_MOVE -> {
                if (scrollY > 0) endPull(listener) else pull.onMove(event.rawX, event.rawY)?.let(listener::onPulled)
            }
            MotionEvent.ACTION_UP -> if (pull.isPulling) listener.onPullEnded(reload = pull.onUp()) else pull.cancel()
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> endPull(listener)
        }
    }

    private fun endPull(listener: PullListener) {
        val wasPulling = pull.isPulling
        pull.cancel()
        if (wasPulling) listener.onPullEnded(reload = false)
    }

    private val location = IntArray(2)
    private var touchedX = 0
    private var touchedY = 0

    /**
     * The view itself may move under the finger as the bars come and go (#138). The page is to know
     * only of the finger's own way, or it would scroll by that much and think it was flung, so for
     * the whole touch the view counts as being where it was at the start.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        followPull(event)
        getLocationInWindow(location)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            touchedX = location[0]
            touchedY = location[1]
        }
        val movedX = location[0] - touchedX
        val movedY = location[1] - touchedY
        if (movedX == 0 && movedY == 0) return super.dispatchTouchEvent(event)
        val steady = MotionEvent.obtain(event)
        steady.offsetLocation(movedX.toFloat(), movedY.toFloat())
        val handled = super.dispatchTouchEvent(steady)
        steady.recycle()
        return handled
    }

    /**
     * Plays something in the background (#132). The page then is not told that the window is hidden,
     * as it would pause its video.
     */
    var keepsPlaying = false

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (visibility == View.VISIBLE || !keepsPlaying) super.onWindowVisibilityChanged(visibility)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs)
        if (privateProfile != null) {
            outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        return connection
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
        if (callback == null || onSearchSelection == null) return super.startActionMode(callback, type)
        return super.startActionMode(SearchSelectionCallback(callback), type)
    }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? {
        if (callback == null || onSearchSelection == null) return super.startActionMode(callback)
        return super.startActionMode(SearchSelectionCallback(callback))
    }

    /** Wraps WebView's own callback; Callback2 keeps the floating toolbar positioned. */
    private inner class SearchSelectionCallback(
        private val delegate: ActionMode.Callback,
    ) : ActionMode.Callback2() {

        /** WebView's own "ウェブ検索", hidden behind ours and kept as the last resort. */
        private var webSearchItem: MenuItem? = null

        /** Any "share text with an app" item; see [readSelectionFromWebView]. */
        private var processTextItem: MenuItem? = null
        private var searching = false
        private var destroyed = false

        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean =
            // WebView fills the menu in onPrepareActionMode; there is nothing to place ours by yet.
            delegate.onCreateActionMode(mode, menu)

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            // WebView drops and re-adds all its items here, every time, so ours is placed afresh too.
            val changed = delegate.onPrepareActionMode(mode, menu)
            placeSearchItem(menu)
            return changed
        }

        private fun placeSearchItem(menu: Menu) {
            menu.removeItem(R.id.action_search_selection)
            val items = (0 until menu.size()).map { menu.getItem(it) }
            val copyTitle = context.getString(android.R.string.copy)
            val copyItem = items.firstOrNull {
                it.itemId == android.R.id.copy || it.title?.toString() == copyTitle
            }
            val webSearchItems = items.filter {
                it.intent == null && SelectionSearch.isWebSearchTitle(it.title)
            }
            // Not a classifier suggestion that happens to have the title: those act on their own.
            webSearchItem = webSearchItems.firstOrNull { it.itemId != android.R.id.textAssist && it.itemId != Menu.NONE }
            processTextItem = items.firstOrNull { it.intent?.action == Intent.ACTION_PROCESS_TEXT }

            // Only a caret (the paste toolbar) or a password: nothing to search.
            if (copyItem == null && webSearchItem == null && processTextItem == null) return

            // One search item is enough, and WebView's may open another browser.
            webSearchItems.forEach { it.isVisible = false }
            // The toolbar sorts by "always" before "if room" and only then by order, so anything
            // less than ALWAYS lands behind every item of WebView's own.
            menu.add(
                Menu.NONE,
                R.id.action_search_selection,
                copyItem?.order ?: Menu.NONE,
                R.string.action_search_selection,
            ).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            if (item.itemId == R.id.action_search_selection) {
                search(mode)
                return true
            }
            return delegate.onActionItemClicked(mode, item)
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            destroyed = true
            delegate.onDestroyActionMode(mode)
        }

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
            if (delegate is ActionMode.Callback2) {
                delegate.onGetContentRect(mode, view, outRect)
            } else {
                super.onGetContentRect(mode, view, outRect)
            }
        }

        private fun search(mode: ActionMode) {
            if (searching) return
            searching = true
            val text = readSelectionFromWebView(mode)
            if (text != null) {
                finishSearch(mode, text)
                return
            }
            // Finishing the mode clears the selection, so it stays open until the page answered.
            val timeout = Runnable { finishSearch(mode, null) }
            postDelayed(timeout, SCRIPT_TIMEOUT_MS)
            evaluateJavascript(SelectionSearch.SELECTED_TEXT_JS) { result ->
                removeCallbacks(timeout)
                finishSearch(mode, SelectionSearch.decodeScriptResult(result))
            }
        }

        /** Runs once per tap; whichever of the script and its timeout comes second is ignored. */
        private fun finishSearch(mode: ActionMode, text: String?) {
            if (!searching) return
            searching = false
            val webSearch = webSearchItem
            when {
                text != null -> {
                    if (!destroyed) mode.finish()
                    onSearchSelection?.invoke(text)
                }
                // WebView knows the text but would not tell: let it send the search out itself.
                webSearch != null && !destroyed -> delegate.onActionItemClicked(mode, webSearch)
                else -> {
                    if (!destroyed) mode.finish()
                    Toast.makeText(context, R.string.toast_selection_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
        }

        /**
         * The selection as WebView itself holds it, which unlike a script also covers cross-origin
         * iframes, closed shadow roots and text fields. WebView has no API for it, but a tap on a
         * PROCESS_TEXT item puts the text into that item's intent: swap in an intent that takes the
         * text and stops there, so no app is launched.
         */
        private fun readSelectionFromWebView(mode: ActionMode): String? {
            val item = processTextItem ?: return null
            if (destroyed) return null
            val original = item.intent
            val capture = CaptureIntent()
            item.intent = capture
            try {
                delegate.onActionItemClicked(mode, item)
            } catch (_: TextCaptured) {
                // Expected.
            } catch (_: ActivityNotFoundException) {
                // WebView went on with the empty intent; the script takes over.
            } finally {
                item.intent = original
            }
            return SelectionSearch.normalize(capture.text)
        }
    }

    /** Has no action or target, so it cannot start anything even if WebView gets past the throw. */
    private class CaptureIntent : Intent() {
        var text: String? = null
            private set

        override fun putExtra(name: String?, value: String?): Intent {
            if (name == EXTRA_PROCESS_TEXT) {
                text = value
                throw TextCaptured()
            }
            return super.putExtra(name, value)
        }
    }

    private class TextCaptured : RuntimeException(null, null, false, false)

    private companion object {
        const val SCRIPT_TIMEOUT_MS = 1_000L

        /** How far a page is pulled to reload it. */
        const val PULL_DP = 80f
    }
}
