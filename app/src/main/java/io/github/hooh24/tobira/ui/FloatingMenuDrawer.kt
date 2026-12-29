package io.github.hooh24.tobira.ui

import kotlin.math.abs

/**
 * How much of the floating ≡ menu is out, and what dragging it does (#173), all in pixels. The card opens at
 * [compact] height. Dragged towards the page it first grows up to [full] height, and only then do its tiles
 * scroll. Towards the address bar the tiles go first, then it shrinks back, and after that it is pulled away.
 */
internal class FloatingMenuDrawer {

    enum class Rest { COMPACT, EXPANDED, CLOSED }

    /** The address bar is at the top, so the card hangs from it and grows downwards. */
    var atTop = false

    var compact = 0f
        private set
    var full = 0f
        private set

    /** Which of the two heights it has when nobody is dragging it. */
    var expanded = false

    var height = 0f

    /**
     * How far the tiles are moved up behind the upper edge, to have the last ones in a card that is not at its
     * full height. Only below a bar at the top: above one at the bottom the drag that would do it grows the card.
     */
    var offset = 0f

    /** Towards the bar. */
    var pulled = 0f

    val isResting: Boolean get() = pulled == 0f && height == heightAt(expanded)

    /** Tiles below the lower edge that [scrollHidden] can still bring in. */
    val hidden: Float get() = if (atTop) (full - height - offset).coerceAtLeast(0f) else 0f

    fun heightAt(expanded: Boolean): Float = if (expanded) full else compact

    /** Where the tiles are once the card has settled: those that are at their end stay there. */
    fun offsetAt(expanded: Boolean): Float {
        val room = full - heightAt(expanded)
        return if (offset > 0f && hidden == 0f) room else offset.coerceAtMost(room)
    }

    /** For new contents or a new place on the screen. */
    fun resize(compact: Float, full: Float) {
        val resting = height == heightAt(expanded)
        this.full = full
        this.compact = compact.coerceAtMost(full)
        height = if (resting) heightAt(expanded) else height.coerceIn(this.compact, full)
        offset = offset.coerceAtMost(full - height)
    }

    /** Dragged by [distance] towards the page. Returns how much of it moved the card. */
    fun drawOut(distance: Float): Float {
        val back = pulled.coerceAtMost(distance)
        pulled -= back
        val grown = (full - height).coerceIn(0f, distance - back)
        height += grown
        offset = offset.coerceAtMost(full - height)
        return back + grown
    }

    /** Dragged by [distance] towards the bar, after the tiles have scrolled as far as they can. */
    fun pushIn(distance: Float) {
        val left = distance - scrollHidden(distance)
        val shrunk = (height - compact).coerceIn(0f, left)
        height -= shrunk
        // The last tiles are at the lower edge by now, and go up with it.
        if (atTop && shrunk > 0f) offset = full - height
        pulled += left - shrunk
    }

    /** Moves the tiles within the card. Returns how much of [distance] that took. */
    fun scrollHidden(distance: Float): Float {
        val moved = hidden.coerceAtMost(distance)
        offset += moved
        return moved
    }

    /**
     * What letting go leads to. [velocity] is positive towards the bar, and from [fling] on it decides. A flick
     * towards the bar closes the menu, unless the drag that began at [startHeight] was about something else: it
     * had made the card larger, or [scrolled] the tiles. Slower ones have to get [threshold] far.
     */
    fun release(startHeight: Float, scrolled: Boolean, velocity: Float, threshold: Float, fling: Float): Rest {
        val moved = height - startHeight
        return when {
            velocity >= fling -> if (pulled > 0f || moved < 0f && !scrolled) Rest.CLOSED else Rest.COMPACT
            pulled > 0f -> if (pulled >= threshold && velocity > -fling) Rest.CLOSED else Rest.COMPACT
            velocity <= -fling -> Rest.EXPANDED
            abs(moved) >= threshold.coerceAtMost((full - compact) / 2) -> if (moved > 0f) Rest.EXPANDED else Rest.COMPACT
            else -> if (startHeight * 2 > compact + full) Rest.EXPANDED else Rest.COMPACT
        }
    }
}
