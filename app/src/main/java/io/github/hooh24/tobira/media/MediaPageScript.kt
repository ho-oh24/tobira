package io.github.hooh24.tobira.media

import org.json.JSONObject

/**
 * The script in every frame that reports its player and obeys the notification's buttons (#132).
 * It runs before the page's own scripts, for players that are never in the document (`new Audio()`).
 */
object MediaPageScript {
    const val JS_NAME = "tobiraMedia"
    const val HEARTBEAT_MS = 5_000L
    const val SKIP_SECONDS = 10

    val PLAY: String = command("play")
    val PAUSE: String = command("pause")

    fun seekTo(positionMs: Long): String = command("seek", positionMs / 1000.0)

    fun skip(seconds: Int): String = command("skip", seconds.toDouble())

    private fun command(name: String, value: Double = 0.0): String =
        JSONObject().put("c", name).put("v", value).toString()

    /**
     * A player counts while it is heard: not muted, not a silent video, not a short sound effect,
     * and not a call (a MediaStream).
     */
    val SOURCE = """
        (function () {
          'use strict';
          const port = window.$JS_NAME;
          if (!port || !window.HTMLMediaElement) return;
          const watched = new WeakSet();
          const playing = new Set();
          let current = null;
          let timer = 0;

          function silentVideo(m) {
            return m.webkitAudioDecodedByteCount === 0 && m.webkitVideoDecodedByteCount > 0;
          }
          function counts(m) {
            if (m.paused || m.ended || m.error || m.muted || m.volume === 0 || m.duration < 5) return false;
            if (window.MediaStream && m.srcObject instanceof MediaStream) return false;
            return playing.has(m) || (m.readyState >= 2 && !silentVideo(m));
          }
          function report() {
            if (!current) return;
            port.postMessage(JSON.stringify({
              s: playing.has(current) ? 'playing' : 'paused',
              p: current.currentTime,
              d: Number.isFinite(current.duration) && current.duration > 0 ? current.duration : null,
              r: Math.min(16, Math.max(0.0625, Math.abs(current.playbackRate))),
              w: current.seeking || current.readyState < 3
            }));
          }
          /** Returns true if that was news, and reported. */
          function check(m) {
            if (counts(m)) {
              if (playing.has(m)) return false;
              playing.add(m);
              current = m;
              if (!timer) timer = setInterval(beat, $HEARTBEAT_MS);
            } else if (playing.delete(m)) {
              if (m === current && playing.size) current = Array.from(playing).pop();
              if (!playing.size) {
                clearInterval(timer);
                timer = 0;
              }
            } else {
              return false;
            }
            report();
            return true;
          }
          function beat() {
            Array.from(playing).forEach(check);
            if (playing.size) report();
          }
          function onEvent(e) {
            const reported = check(e.currentTarget);
            if (!reported && e.type !== 'timeupdate' && e.currentTarget === current) report();
          }
          function watch(m) {
            if (!(m instanceof HTMLMediaElement) || watched.has(m)) return;
            watched.add(m);
            for (const type of ['playing', 'pause', 'ended', 'waiting', 'seeked', 'ratechange',
              'durationchange', 'volumechange', 'timeupdate', 'emptied', 'error']) {
              m.addEventListener(type, onEvent);
            }
          }
          for (const type of ['play', 'playing', 'timeupdate']) {
            document.addEventListener(type, function (e) { watch(e.target); }, true);
          }
          const nativePlay = HTMLMediaElement.prototype.play;
          HTMLMediaElement.prototype.play = function play() {
            watch(this);
            return nativePlay.apply(this, arguments);
          };

          function seek(m, seconds) {
            if (Number.isFinite(seconds) && Number.isFinite(m.duration)) {
              m.currentTime = Math.min(m.duration, Math.max(0, seconds));
            }
          }
          port.addEventListener('message', function (e) {
            if (!current) return;
            const message = JSON.parse(e.data);
            switch (message.c) {
              case 'play':
                nativePlay.call(current).catch(function () { report(); });
                break;
              case 'pause':
                new Set(playing).add(current).forEach(function (m) { m.pause(); });
                break;
              case 'seek':
                seek(current, message.v);
                break;
              case 'skip':
                seek(current, current.currentTime + message.v);
                break;
            }
          });
          window.addEventListener('pagehide', function () {
            if (current) port.postMessage('{"s":"gone"}');
          });
        })();
    """.trimIndent()
}
