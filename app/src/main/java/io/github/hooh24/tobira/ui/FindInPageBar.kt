package io.github.hooh24.tobira.ui

import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.WebView
import androidx.core.view.SoftwareKeyboardControllerCompat
import androidx.core.widget.doAfterTextChanged
import io.github.hooh24.tobira.browser.FindInPage
import io.github.hooh24.tobira.databinding.ViewFindBarBinding

/**
 * Find in page (#85): the bar above the bottom bar, searching the active tab's WebView as the
 * query is typed. Closing it removes the highlights and forgets the query.
 */
class FindInPageBar(
    private val binding: ViewFindBarBinding,
    /** The active tab's WebView. */
    private val webViewProvider: () -> WebView?,
) {
    /** The WebView being searched; null while the bar is closed. */
    private var webView: WebView? = null

    /** The page was replaced since the last search; search again once it has loaded. */
    private var pageReplaced = false

    /** The keyboard cannot open until the closing menu gives the window its focus back. */
    private var keyboardPending = false

    private val query: String get() = binding.findInput.text?.toString().orEmpty()

    init {
        binding.findInput.doAfterTextChanged { search() }
        binding.findInput.setOnEditorActionListener { _, actionId, event ->
            val isSearchAction = actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_NEXT ||
                actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isSearchAction) move(forward = true)
            isSearchAction
        }
        // A tap on the page takes the focus but leaves the keyboard open. Posted, so that another
        // input taking the focus over (address bar, a field in the page) keeps or reopens it.
        binding.findInput.setOnFocusChangeListener { input, hasFocus ->
            if (!hasFocus) {
                input.post { if (input.rootView.findFocus()?.onCheckIsTextEditor() != true) hideKeyboard() }
            }
        }
        binding.btnFindPrevious.setOnClickListener { move(forward = false) }
        binding.btnFindNext.setOnClickListener { move(forward = true) }
        binding.btnFindClose.setOnClickListener { close() }
        showResult(0, 0)
    }

    fun isShowing(): Boolean = binding.root.visibility == View.VISIBLE

    fun open() {
        if (webViewProvider() == null) return
        binding.root.visibility = View.VISIBLE
        attachWebView()
        binding.findInput.requestFocus()
        binding.findInput.selectAll()
        if (binding.findInput.hasWindowFocus()) showKeyboard() else keyboardPending = true
    }

    /** Returns true if the bar was showing. */
    fun close(): Boolean {
        if (!isShowing()) return false
        clearInputFocus()
        detachWebView()
        pageReplaced = false
        // Hidden first, so that emptying the input does not start a search.
        binding.root.visibility = View.GONE
        binding.findInput.setText("")
        showResult(0, 0)
        return true
    }

    fun clearInputFocus() {
        keyboardPending = false
        if (!binding.findInput.hasFocus()) return
        binding.findInput.clearFocus()
        hideKeyboard()
    }

    fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus || !keyboardPending) return
        keyboardPending = false
        binding.findInput.post { if (binding.findInput.hasFocus()) showKeyboard() }
    }

    /** Call before another tab's WebView is shown; does nothing if the same tab stays active. */
    fun onActiveTabChanging() {
        if (webView !== webViewProvider()) close()
    }

    /** The active tab started loading a page: the matches so far are gone. */
    fun onPageStarted() {
        if (!isShowing()) return
        attachWebView()
        pageReplaced = true
        showResult(0, 0)
    }

    /**
     * The active tab's page has loaded. Also reported for jumps within a page, where searching
     * again would scroll away from the jump target.
     */
    fun onPageFinished() {
        if (!isShowing() || !pageReplaced) return
        pageReplaced = false
        search()
    }

    private fun search() {
        if (!isShowing()) return
        val target = attachWebView() ?: return
        val text = query
        if (text.isEmpty()) {
            target.clearMatches()
            showResult(0, 0)
        } else {
            target.findAllAsync(text)
        }
    }

    private fun move(forward: Boolean) {
        if (query.isNotEmpty()) webView?.findNext(forward)
    }

    /** Follows the tab to a new WebView (night mode switch, renderer crash). */
    private fun attachWebView(): WebView? {
        val current = webViewProvider()
        if (current === webView) return current
        detachWebView()
        webView = current
        current?.setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
            // Counts are partial until then, starting from 0.
            if (isDoneCounting && webView === current) showResult(activeMatchOrdinal, numberOfMatches)
        }
        return current
    }

    private fun detachWebView() {
        val old = webView ?: return
        webView = null
        old.setFindListener(null)
        // Detached means destroyed: nothing left to clear.
        if (old.isAttachedToWindow) old.clearMatches()
    }

    private fun showResult(activeMatchOrdinal: Int, numberOfMatches: Int) {
        val text = query
        binding.txtFindCount.text = FindInPage.countText(text, activeMatchOrdinal, numberOfMatches)
        val canMove = FindInPage.canMove(text, numberOfMatches)
        for (button in listOf(binding.btnFindPrevious, binding.btnFindNext)) {
            button.isEnabled = canMove
            button.alpha = if (canMove) 1f else DISABLED_ALPHA
        }
    }

    private fun showKeyboard() {
        SoftwareKeyboardControllerCompat(binding.findInput).show()
    }

    private fun hideKeyboard() {
        SoftwareKeyboardControllerCompat(binding.findInput).hide()
    }

    private companion object {
        const val DISABLED_ALPHA = 0.35f
    }
}
