package io.github.hooh24.tobira.browser

import android.webkit.WebSettings

/**
 * Text size of web pages (#93), one setting for every site. It is a percentage of the size WebView
 * starts with, which already follows the device's font size, so [DEFAULT] changes nothing.
 */
object TextZoom {
    const val DEFAULT = 100
    const val MIN = 50
    const val MAX = 200
    const val STEP = 10

    fun coerce(percent: Int): Int = percent.coerceIn(MIN, MAX)

    /** The next multiple of [STEP] above ([direction] > 0) or below [percent], within the limits. */
    fun step(percent: Int, direction: Int): Int {
        val next = if (direction > 0) {
            Math.floorDiv(percent, STEP) + 1
        } else {
            -Math.floorDiv(-percent, STEP) - 1
        }
        return coerce(next * STEP)
    }

    /** `WebSettings.textZoom` for [percent] of [deviceZoom], the value a new WebView has. */
    fun effective(deviceZoom: Int, percent: Int): Int =
        ((deviceZoom.toLong() * coerce(percent) + 50) / 100).toInt().coerceAtLeast(1)
}

/** Applies [percent] to the WebViews of one activity. */
class TextZoomController(percent: Int) {
    private var percent = TextZoom.coerce(percent)

    /** The device's own size, the same for every new WebView of an activity. */
    private var deviceZoom = TextZoom.DEFAULT

    /** Call once for a WebView that was just created. */
    fun init(settings: WebSettings) {
        deviceZoom = settings.textZoom
        apply(settings)
    }

    /** Returns whether the size changed; the open WebViews then need [apply]. */
    fun setPercent(value: Int): Boolean {
        val coerced = TextZoom.coerce(value)
        if (coerced == percent) return false
        percent = coerced
        return true
    }

    fun apply(settings: WebSettings) {
        settings.textZoom = TextZoom.effective(deviceZoom, percent)
    }
}
