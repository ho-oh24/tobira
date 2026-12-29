package io.github.hooh24.tobira.browser

import android.webkit.WebResourceRequest
import io.github.hooh24.tobira.adblock.CosmeticCss

interface RequestFilter {
    /**
     * Pure filtering hook called from WebViewClient.shouldInterceptRequest on a background thread.
     * Implementations MUST NOT call any WebView methods; use only [pageUrl] snapshot and [request].
     */
    fun shouldBlock(pageUrl: String?, request: WebResourceRequest): Boolean

    /** CSS hiding ad slots on the page at [pageUrl] (#91), or null for none. Main thread. */
    fun cosmeticCss(pageUrl: String?): CosmeticCss? = null
}

object NoOpRequestFilter : RequestFilter {
    override fun shouldBlock(pageUrl: String?, request: WebResourceRequest): Boolean = false
}
