package io.github.hooh24.tobira.adblock

import android.webkit.WebView
import org.json.JSONObject

/**
 * Puts the element-hiding stylesheet (#91) into the page as `<style id="tobira-cosmetic-filter">`.
 * Where the page's CSP refuses inline styles, a constructed stylesheet is adopted instead.
 * The scripts check the host, since the page may have changed by the time they run.
 */
internal object CosmeticStyle {

    /** Inserts or updates the stylesheet. Repeating it with the same [css] changes nothing. */
    fun apply(view: WebView, pageUrl: String, css: CosmeticCss) {
        val host = UrlParts.host(pageUrl) ?: return
        view.evaluateJavascript(applyScript(host, css), null)
    }

    /** [apply], but sends the (large) stylesheet only if the page doesn't have it already. */
    fun ensure(view: WebView, pageUrl: String, css: CosmeticCss) {
        val host = UrlParts.host(pageUrl) ?: return
        view.evaluateJavascript(checkScript(host, css)) { present ->
            if (present == "false") apply(view, pageUrl, css)
        }
    }

    private fun checkScript(host: String, css: CosmeticCss): String =
        """
        (function (host, key) {
          if (location.hostname !== host) return true;
          var style = document.getElementById('$STYLE_ID');
          if (!style || style.getAttribute('data-key') !== key) return false;
          return !!style.sheet || Array.from(document.adoptedStyleSheets).indexOf(window.__tobiraCosmeticSheet) >= 0;
        })(${JSONObject.quote(host)}, ${JSONObject.quote(css.key)})
        """.trimIndent()

    // Not trimIndent(): it would split and rejoin the whole stylesheet. The script puts the two parts
    // together, so that the big one needs quoting only once for all pages.
    internal fun applyScript(host: String, css: CosmeticCss): String =
        "$APPLY_FUNCTION(${JSONObject.quote(host)}, ${JSONObject.quote(css.key)}, ${css.generic.quoted} + ${css.specific.quoted})"

    private const val STYLE_ID = "tobira-cosmetic-filter"

    private const val APPLY_FUNCTION = """
        (function (host, key, css) {
          if (location.hostname !== host) return;
          var root = document.head || document.documentElement;
          if (!root) return;
          var style = document.getElementById('$STYLE_ID');
          if (!style) {
            style = document.createElement('style');
            style.id = '$STYLE_ID';
          }
          if (style.getAttribute('data-key') !== key) {
            style.textContent = css;
            style.setAttribute('data-key', key);
          }
          if (!style.isConnected) root.appendChild(style);
          if (style.sheet) return;
          try {
            var sheet = window.__tobiraCosmeticSheet || new CSSStyleSheet();
            window.__tobiraCosmeticSheet = sheet;
            sheet.replaceSync(css);
            var adopted = Array.from(document.adoptedStyleSheets);
            if (adopted.indexOf(sheet) < 0) document.adoptedStyleSheets = adopted.concat([sheet]);
          } catch (e) {}
        })"""
}
