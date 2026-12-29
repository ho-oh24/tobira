package io.github.hooh24.tobira.ui

import kotlin.math.abs

/**
 * Pulling a page down past its top to reload it (#166), in pixels of the screen. Only WebView knows
 * that nothing on the page takes the drag, a map or a list of its own, so it begins with
 * [onOverscrolledTop], and not with where the finger went.
 */
class PullGesture(private val slop: Float, private val threshold: Float) {
    private var downX = 0f
    private var downY = 0f
    private var x = 0f
    private var y = 0f
    private var pullStartY = 0f
    private var possible = false

    var isPulling = false
        private set

    fun onDown(x: Float, y: Float) {
        downX = x
        downY = y
        this.x = x
        this.y = y
        possible = true
        isPulling = false
    }

    /** The page was dragged down and is at its top already. */
    fun onOverscrolledTop() {
        if (!possible || isPulling) return
        val dy = y - downY
        if (dy < slop || dy < abs(x - downX) * DOWN_BIAS) return
        isPulling = true
        pullStartY = y
    }

    /** How far it is pulled, where 1 is enough to reload; null while it is not. */
    fun onMove(x: Float, y: Float): Float? {
        this.x = x
        this.y = y
        return if (isPulling) ((y - pullStartY) / threshold).coerceAtLeast(0f) else null
    }

    /** Returns whether to reload. */
    fun onUp(): Boolean {
        val pulled = isPulling && y - pullStartY >= threshold
        cancel()
        return pulled
    }

    /** Another finger, or the page scrolled after all. */
    fun cancel() {
        possible = false
        isPulling = false
    }

    private companion object {
        const val DOWN_BIAS = 1.5f
    }
}
