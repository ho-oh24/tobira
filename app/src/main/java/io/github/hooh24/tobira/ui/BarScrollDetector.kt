package io.github.hooh24.tobira.ui

/**
 * Decides when the bars go away as the page is scrolled, and when they come back (#138). Fed with
 * the finger and the scroll position of the page in front; the finger is measured on the screen,
 * as the page itself moves along with the bars.
 *
 * They only go away for a finger that scrolls the page down, or the fling it leaves behind: pages
 * also scroll by themselves, to an anchor for example. They come back for a finger moving down even
 * if the page cannot scroll, as it may have become short meanwhile.
 *
 * What scrolls may also be a part of the page, named by `part`; null is the page itself. Only one is
 * followed at a time, the one scrolled last.
 */
class BarScrollDetector(
    /** How far the page has to be scrolled down. */
    private val hideDistance: Float,
    /** How far the finger has to move down, or the page to scroll up. */
    private val showDistance: Float,
) {
    enum class Action { HIDE, SHOW }

    var hidden = false
        private set

    private var fingerDown = false

    /** The current or last touch is one finger's, so that it says which way the page is scrolled. */
    private var following = false

    /** False from when the bars came back without the finger asking for it until the next touch. */
    private var mayHide = false

    /** Where the finger last turned around, or the bars last came or went. */
    private var turnX = 0f
    private var turnY = 0f
    private var lastX = 0f
    private var lastY = 0f

    /** The scroll position then; the farthest one the other way since. */
    private var turnScroll = 0
    private var lastScroll = 0

    /** What [lastScroll] is the position of. */
    private var part: String? = null

    /** [scrollY] is the page's own position. */
    fun onDown(x: Float, y: Float, scrollY: Int) {
        fingerDown = true
        following = true
        mayHide = true
        lastX = x
        lastY = y
        if (part == null) lastScroll = scrollY
        turnHere()
    }

    fun onMove(x: Float, y: Float): Action? {
        if (!following) return null
        lastX = x
        lastY = y
        if (if (hidden) y < turnY else y > turnY) turnHere()
        if (!hidden || !TabBarRow.isSwipeUp(x - turnX, turnY - y, showDistance)) return null
        return show()
    }

    /** From here on it is a pinch or the like. */
    fun onSecondFinger() {
        following = false
    }

    fun onUp() {
        fingerDown = false
    }

    /** [canHide] is only asked when everything else speaks for hiding them. */
    fun onScroll(scrollY: Int, part: String? = null, canHide: () -> Boolean): Action? {
        // Positions of different things say nothing about each other.
        if (part != this.part) onScrollAdjusted(scrollY, part)
        lastScroll = scrollY
        if (hidden) {
            if (scrollY <= 0) return showUnasked()
            // Until the finger lifts, its own way decides.
            turnScroll = if (fingerDown) scrollY else maxOf(turnScroll, scrollY)
            return if (turnScroll - scrollY >= showDistance) showUnasked() else null
        }
        turnScroll = minOf(turnScroll, scrollY)
        if (!mayHide || !following || turnY - lastY < hideDistance * FINGER_SHARE) return null
        if (scrollY - turnScroll < hideDistance || !canHide()) return null
        hidden = true
        turnHere()
        return Action.HIDE
    }

    /** The page took another size or place, and scrolled because of that: nobody's doing. */
    fun onScrollAdjusted(scrollY: Int, part: String? = null) {
        this.part = part
        lastScroll = scrollY
        turnScroll = scrollY
    }

    /**
     * The bars have come to rest, with the page itself at [scrollY]. Losing them can make a page so
     * short that it is at its top now.
     */
    fun onSettled(scrollY: Int): Action? {
        // A part of the page has reported where it is now, if that changed.
        onScrollAdjusted(if (part == null) scrollY else lastScroll, part)
        return if (hidden && lastScroll <= 0) showUnasked() else null
    }

    /** The bars were brought back for another reason, and stay until the next touch. */
    fun onShown() {
        showUnasked()
    }

    private fun show(): Action {
        hidden = false
        turnHere()
        return Action.SHOW
    }

    private fun showUnasked(): Action {
        mayHide = false
        return show()
    }

    private fun turnHere() {
        turnX = lastX
        turnY = lastY
        turnScroll = lastScroll
    }

    companion object {
        /** A flick scrolls much farther than the finger goes, so that has to do only part of the way. */
        private const val FINGER_SHARE = 0.5f

        /**
         * Whether a page that can be scrolled by [scrollRoom] in all still can once the bars, taking
         * [barsHeight], are gone, by [minRoom] at least.
         */
        fun isLongEnough(scrollRoom: Int, barsHeight: Int, minRoom: Float): Boolean =
            scrollRoom - barsHeight >= minRoom
    }
}
