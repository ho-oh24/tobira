package io.github.hooh24.tobira.browser

import org.json.JSONTokener

/** Pure parts of searching the text selected in a page (#26). */
internal object SelectionSearch {
    private val WHITESPACE = Regex("\\s+")

    /** Chromium's `actionbar_web_search` title; its item id is not reachable from the app. */
    private val WEB_SEARCH_TITLES = setOf("ウェブ検索", "web search")

    fun normalize(text: String?): String? =
        text?.replace(WHITESPACE, " ")?.trim()?.takeIf { it.isNotEmpty() }

    /** evaluateJavascript hands back the value JSON-encoded. */
    fun decodeScriptResult(result: String?): String? =
        normalize(runCatching { JSONTokener(result).nextValue() as? String }.getOrNull())

    fun isWebSearchTitle(title: CharSequence?): Boolean =
        title?.toString()?.trim()?.lowercase() in WEB_SEARCH_TITLES

    /**
     * Selected text of the focused text field or the page, through open shadow roots and
     * same-origin iframes. Never reads password fields.
     */
    const val SELECTED_TEXT_JS = """(function(){
  function read(win) {
    var e = win.document.activeElement;
    while (e && e.shadowRoot && e.shadowRoot.activeElement) e = e.shadowRoot.activeElement;
    var root = e && e.getRootNode ? e.getRootNode() : null;
    if (e && (e.tagName === 'INPUT' || e.tagName === 'TEXTAREA') && e.type !== 'password') {
      try {
        var t = e.value.substring(e.selectionStart, e.selectionEnd);
        if (t.trim()) return t;
      } catch (x) {}
    }
    var s = String(win.getSelection() || '');
    if (s.trim()) return s;
    if (root && root !== win.document && root.getSelection) {
      s = String(root.getSelection() || '');
      if (s.trim()) return s;
    }
    for (var i = 0; i < win.frames.length; i++) {
      try {
        s = read(win.frames[i]);
        if (s) return s;
      } catch (x) {}
    }
    return '';
  }
  return read(window);
})()"""
}
