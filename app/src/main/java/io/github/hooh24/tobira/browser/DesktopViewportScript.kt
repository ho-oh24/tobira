package io.github.hooh24.tobira.browser

/**
 * Forces a desktop layout viewport width when desktop mode is active.
 *
 * Android WebView honors `<meta name="viewport" content="width=device-width">` even with
 * `useWideViewPort` and `loadWithOverviewMode` enabled, leaving responsive sites in their mobile
 * layout. Rewriting the viewport meta tag at document start (and watching for dynamic updates)
 * gives sites a desktop-width layout viewport.
 */
object DesktopViewportScript {
    const val DESKTOP_VIEWPORT_WIDTH = 1024
    const val VIEWPORT_CONTENT = "width=$DESKTOP_VIEWPORT_WIDTH"

    val SOURCE = """
        (function () {
          'use strict';
          if (window !== window.top || window.__tobiraDesktopViewport) return;
          window.__tobiraDesktopViewport = true;
          const CONTENT = '$VIEWPORT_CONTENT';

          function apply() {
            const metas = document.querySelectorAll('meta[name="viewport" i]');
            if (metas.length > 0) {
              for (let i = 0; i < metas.length; i++) {
                if (metas[i].getAttribute('content') !== CONTENT) {
                  metas[i].setAttribute('content', CONTENT);
                }
              }
            } else if (document.head) {
              const meta = document.createElement('meta');
              meta.setAttribute('name', 'viewport');
              meta.setAttribute('content', CONTENT);
              document.head.appendChild(meta);
            }
          }

          apply();
          const observer = new MutationObserver(apply);
          observer.observe(document, {
            childList: true,
            subtree: true,
            attributes: true,
            attributeFilter: ['content', 'name']
          });
          if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', apply, { once: true });
          }
        })();
    """.trimIndent()
}
