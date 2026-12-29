package io.github.hooh24.tobira.browser

import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Keeps the pages that were left in memory, so back shows them as they were instead of loading them
 * from the top again (#118).
 */
internal object BackForwardCache {

    /** Has to come before [webView] loads anything. */
    fun enable(webView: WebView) {
        // Without the script, pages would come back scrolled to the wrong place.
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.BACK_FORWARD_CACHE) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        ) {
            return
        }
        WebViewCompat.addDocumentStartJavaScript(webView, KEEP_SCROLL_JS, setOf("*"))
        WebSettingsCompat.setBackForwardCacheEnabled(webView.settings, true)
    }

    /**
     * WebView brings a page back where it was, but moments later scrolls it to where the page before
     * it stood (seen in WebView 133). This undoes that once, in the scroll event, which comes before
     * the page is drawn. A touch means the user is scrolling.
     */
    private val KEEP_SCROLL_JS = """
        (function () {
          'use strict';
          if (window.top !== window) return;
          let x = 0;
          let y = 0;
          let until = 0;
          function putBack() {
            if (performance.now() > until) return;
            if (Math.abs(scrollX - x) < 2 && Math.abs(scrollY - y) < 2) return;
            until = 0;
            window.scrollTo({ left: x, top: y, behavior: 'instant' });
          }
          addEventListener('pagehide', function () {
            x = scrollX;
            y = scrollY;
          }, true);
          addEventListener('pageshow', function (e) {
            if (e.persisted) until = performance.now() + 500;
          }, true);
          document.addEventListener('scroll', putBack, true);
          for (const type of ['touchstart', 'wheel', 'keydown']) {
            addEventListener(type, function () { until = 0; }, { capture: true, passive: true });
          }
        })();
    """.trimIndent()
}
