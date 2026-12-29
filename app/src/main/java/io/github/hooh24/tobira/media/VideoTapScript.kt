package io.github.hooh24.tobira.media

/**
 * The script in every frame that skips a video by double taps at its left or right (#165), as on
 * YouTube; more taps go on. It reports how far, in seconds, for [io.github.hooh24.tobira.ui.SkipBubble].
 *
 * The first tap is the page's as ever, so a player shows its controls or pauses; the ones after it
 * never reach the page. It listens for touches only once there is a video worth skipping in.
 */
object VideoTapScript {
    const val JS_NAME = "tobiraVideoTap"
    private const val MAX_SECONDS = 3600
    private const val SKIP = MediaPageScript.SKIP_SECONDS

    /** Seconds; what is shorter is more of an animation. */
    private const val MIN_DURATION = 15

    /** Null for anything the script does not send; pages can write to it too. */
    fun parse(data: String?): Int? =
        data?.toIntOrNull()?.takeIf { it != 0 && it % SKIP == 0 && it in -MAX_SECONDS..MAX_SECONDS }

    val SOURCE = """
        (function () {
          'use strict';
          const port = window.$JS_NAME;
          if (!port || !window.HTMLVideoElement) return;
          const DOUBLE_TAP_MS = 300;
          const CHAIN_MS = 700;
          const TAP_MS = 250;
          const SLOP = 24;
          const NEAR = 80;
          const CONTROLS = 'button,a[href],input,select,textarea,[role="button"],[role="slider"],[role="link"]';
          let listening = false;
          let down = null;
          let last = null;
          let taking = false;
          let swallowUntil = 0;

          function skippable(v) {
            return v instanceof HTMLVideoElement && Number.isFinite(v.duration) && v.duration > $MIN_DURATION && !v.loop;
          }
          function videoAt(x, y) {
            let best = null;
            let bestArea = 0;
            for (const v of document.querySelectorAll('video')) {
              if (!skippable(v)) continue;
              const r = v.getBoundingClientRect();
              if (x < r.left || x > r.right || y < r.top || y > r.bottom) continue;
              const area = r.width * r.height;
              if (r.width >= 160 && area > bestArea) {
                best = v;
                bestArea = area;
              }
            }
            return best;
          }
          /** -1 at the left, 1 at the right, 0 in the middle. */
          function sideOf(v, x) {
            const r = v.getBoundingClientRect();
            const at = (x - r.left) / r.width;
            return at < 0.36 ? -1 : at > 0.64 ? 1 : 0;
          }
          function onControl(e) {
            const t = e.composedPath ? e.composedPath()[0] : e.target;
            return t instanceof Element && t.closest(CONTROLS) !== null;
          }
          function stop(e) {
            e.stopImmediatePropagation();
            if (e.cancelable) e.preventDefault();
          }

          function onDown(e) {
            if (e.pointerType !== 'touch') return;
            if (!e.isPrimary) {
              down = null;
              last = null;
              return;
            }
            taking = false;
            const x = e.clientX;
            const y = e.clientY;
            const v = videoAt(x, y);
            const side = v && !onControl(e) ? sideOf(v, x) : 0;
            down = side ? { v: v, side: side, x: x, y: y, at: e.timeStamp, paused: v.paused } : null;
            if (!down || !last || last.v !== v || last.side !== side ||
                e.timeStamp - last.at > (last.skipped ? CHAIN_MS : DOUBLE_TAP_MS) ||
                Math.hypot(x - last.x, y - last.y) > NEAR) {
              last = null;
              return;
            }
            taking = true;
            e.stopImmediatePropagation();
          }
          function onUp(e) {
            if (e.pointerType !== 'touch' || !e.isPrimary) return;
            const tap = down;
            down = null;
            if (taking) e.stopImmediatePropagation();
            if (!tap || e.timeStamp - tap.at > TAP_MS || Math.hypot(e.clientX - tap.x, e.clientY - tap.y) > SLOP) {
              last = null;
              return;
            }
            if (!taking) {
              last = { v: tap.v, side: tap.side, x: tap.x, y: tap.y, at: e.timeStamp, skipped: 0, paused: tap.paused };
              return;
            }
            last.at = e.timeStamp;
            last.skipped += tap.side * $SKIP;
            swallowUntil = e.timeStamp + 400;
            const v = tap.v;
            v.currentTime = Math.min(v.duration, Math.max(0, v.currentTime + tap.side * $SKIP));
            // The first tap paused it on the page's behalf.
            if (!last.paused && v.paused) v.play().catch(function () {});
            port.postMessage(String(last.skipped));
          }
          function onCancel() {
            down = null;
            last = null;
          }
          function listen() {
            if (listening) return;
            listening = true;
            const passive = { capture: true, passive: true };
            const active = { capture: true, passive: false };
            window.addEventListener('pointerdown', onDown, passive);
            window.addEventListener('pointerup', onUp, passive);
            window.addEventListener('pointercancel', onCancel, passive);
            window.addEventListener('touchstart', function (e) { if (taking) e.stopImmediatePropagation(); }, passive);
            // Keeps the click and the zoom of a double tap from following. Does not hold up scrolling.
            window.addEventListener('touchend', function (e) { if (taking) stop(e); }, active);
            for (const type of ['mousedown', 'mouseup', 'click', 'dblclick']) {
              window.addEventListener(type, function (e) { if (e.isTrusted && e.timeStamp < swallowUntil) stop(e); }, active);
            }
          }
          for (const type of ['loadedmetadata', 'durationchange', 'play', 'playing']) {
            document.addEventListener(type, function (e) { if (skippable(e.target)) listen(); }, true);
          }
        })();
    """.trimIndent()
}
