package io.github.hooh24.tobira.media

import org.json.JSONException
import org.json.JSONObject

/** What a frame says about its player (#132). Any page can send one, true or not. */
data class MediaReport(
    val state: State,
    val positionMs: Long = 0,
    /** Null when unknown or endless, like a live stream; such a player cannot be sought. */
    val durationMs: Long? = null,
    val rate: Float = 1f,
    val buffering: Boolean = false,
) {
    enum class State { PLAYING, PAUSED, GONE }

    val isPlaying: Boolean get() = state == State.PLAYING

    companion object {
        const val MAX_LENGTH = 256
        private const val MAX_SECONDS = 30.0 * 24 * 60 * 60
        private const val MIN_RATE = 0.0625
        private const val MAX_RATE = 16.0

        /** Null unless all of [text] is sound. */
        fun parse(text: String?): MediaReport? {
            if (text == null || text.length > MAX_LENGTH) return null
            val json = try {
                JSONObject(text)
            } catch (_: JSONException) {
                return null
            }
            val state = when (json.opt("s")) {
                "playing" -> State.PLAYING
                "paused" -> State.PAUSED
                "gone" -> return MediaReport(State.GONE)
                else -> return null
            }
            val position = json.number("p")?.takeIf { it in 0.0..MAX_SECONDS } ?: return null
            val rate = json.number("r")?.takeIf { it in MIN_RATE..MAX_RATE } ?: return null
            val buffering = json.opt("w") as? Boolean ?: return null
            val duration = if (json.isNull("d")) {
                null
            } else {
                json.number("d")?.takeIf { it > 0.0 && it <= MAX_SECONDS } ?: return null
            }
            val durationMs = duration?.let { (it * 1000).toLong() }
            return MediaReport(
                state = state,
                positionMs = (position * 1000).toLong().coerceAtMost(durationMs ?: Long.MAX_VALUE),
                durationMs = durationMs,
                rate = rate.toFloat(),
                buffering = buffering,
            )
        }

        private fun JSONObject.number(key: String): Double? =
            (opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() }
    }
}
