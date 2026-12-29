package io.github.hooh24.tobira.ui

import kotlin.math.abs

/**
 * Where the row of tab cards (#103) comes to rest: always with one card in the middle. Offsets are
 * scroll positions, 0 with the first card in the middle and one card pitch more for each next one.
 */
internal object TabStripSnap {

    /** The card closest to the middle at [offset]; never beyond the first or the last one. */
    fun nearest(offset: Int, cardPitch: Int, count: Int): Int {
        if (cardPitch <= 0 || count <= 0) return 0
        return Math.floorDiv(offset + cardPitch / 2, cardPitch).coerceIn(0, count - 1)
    }

    /**
     * The card to land on when let go at [offset] with [velocity] (dp/s), which would carry the row
     * [reach] further. The finger came down at [from]. However weak, a flick goes on to the next
     * card at least, and so does a short drag. A flick that speeds up cards on their way to
     * [headedFor] goes on past that card.
     */
    fun landing(
        offset: Int,
        velocity: Float,
        reach: Int,
        from: Int,
        cardPitch: Int,
        count: Int,
        headedFor: Int? = null,
    ): Int {
        if (cardPitch <= 0 || count <= 0) return 0
        val nearest = nearest(offset + reach, cardPitch, count)
        val dragged = offset - from
        val shortDrag = (cardPitch * TabStripTuning.SHORT_DRAG_FRACTION).toInt()
        val flicked = abs(velocity) >= TabStripTuning.FLICK_SPEED_DP
        // Letting go on the way back from a drag is no wish to move on.
        val moveOn = flicked || (abs(dragged) >= maxOf(shortDrag, 1) && velocity * dragged >= 0f)
        if (!moveOn) return nearest

        val forward = if (flicked) velocity > 0f else dragged > 0
        val candidates = mutableListOf(nearest)
        if (flicked) candidates += next(offset, forward, cardPitch, 0)
        // A card that was all but in the middle when touched counts as the one to leave.
        if (if (forward) dragged >= 0 else dragged <= 0) candidates += next(from, forward, cardPitch, shortDrag)
        if (flicked && headedFor != null) candidates += if (forward) headedFor + 1 else headedFor - 1
        return (if (forward) candidates.max() else candidates.min()).coerceIn(0, count - 1)
    }

    /** The first card beyond [offset] that way, leaving out one within [tolerance] of the middle. */
    private fun next(offset: Int, forward: Boolean, cardPitch: Int, tolerance: Int): Int =
        if (forward) {
            Math.floorDiv(offset + tolerance, cardPitch) + 1
        } else {
            Math.floorDiv(offset - tolerance - 1, cardPitch)
        }
}
