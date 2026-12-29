package io.github.hooh24.tobira.browser

import org.json.JSONException
import org.json.JSONObject

/**
 * A part of a page was scrolled rather than the page itself (#138): many web apps keep the page as
 * high as the window and scroll a box or a frame in it, of which WebView says nothing. In pixels.
 */
data class PartScroll(
    /** Tells the scrolled parts apart, those of other frames too. */
    val id: String,
    val scrollY: Int,
    /** How far it can be scrolled in all. */
    val scrollRoom: Int,
    val height: Int,
) {
    /** Bars only follow what takes up most of the page, not a text field or an embedded list. */
    fun isMainPartOf(pageHeight: Int): Boolean = pageHeight > 0 && height * 2 >= pageHeight

    companion object {
        const val JS_NAME = "tobiraScroll"
        private const val MAX_ID = 40

        /** Null for anything the script does not send; pages can write to it too. */
        fun parse(data: String?): PartScroll? = try {
            val json = JSONObject(data.orEmpty())
            PartScroll(
                id = json.getString("i"),
                scrollY = json.getInt("y"),
                scrollRoom = json.getInt("r"),
                height = json.getInt("h"),
            ).takeIf { it.id.isNotEmpty() && it.id.length <= MAX_ID }
        } catch (_: JSONException) {
            null
        }

        /** Runs in every frame. Lists laid out from the bottom up count from 0 down to minus their room. */
        val SOURCE = """
            (function () {
              'use strict';
              const port = window.$JS_NAME;
              if (!port) return;
              const isPage = window === window.top;
              const frame = Math.random().toString(36).slice(2, 12);
              const known = new WeakMap();
              let count = 0;
              let scrolled = null;

              function report() {
                const part = scrolled;
                scrolled = null;
                let state = known.get(part);
                if (!state) {
                  state = {
                    id: frame + '.' + (++count),
                    y: NaN,
                    fromEnd: getComputedStyle(part).flexDirection === 'column-reverse'
                  };
                  known.set(part, state);
                }
                const room = part.scrollHeight - part.clientHeight;
                const y = part.scrollTop + (state.fromEnd ? room : 0);
                if (y === state.y) return;
                state.y = y;
                const scale = window.devicePixelRatio || 1;
                port.postMessage(JSON.stringify({
                  i: state.id,
                  y: Math.round(y * scale),
                  r: Math.round(room * scale),
                  h: Math.round(part.clientHeight * scale)
                }));
              }
              window.addEventListener('scroll', function (e) {
                if (e.target === document && isPage) return;
                const part = e.target === document ? document.scrollingElement : e.target;
                if (!(part instanceof Element) || part.clientHeight * 2 < window.innerHeight) return;
                if (!scrolled) requestAnimationFrame(report);
                scrolled = part;
              }, { capture: true, passive: true });
            })();
        """.trimIndent()
    }
}
