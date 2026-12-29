package io.github.hooh24.tobira.ui

import kotlin.math.abs
import kotlin.math.pow

/**
 * The feel of scrolling the row of tab cards (#103); adjust it here. The reach and the time of a
 * flick lie between two versions that were tried: one glided on for too long (700 dp, up to 2200 ms),
 * the other stopped too soon (240 dp, up to 600 ms).
 */
internal object TabStripTuning {
    /** Up to this speed, an everyday light flick, a flick goes on by a single card. */
    const val ONE_CARD_SPEED_DP = 1400f
    /** From this speed on, a flick gets the whole reach below; in between, more and more of it. */
    const val FULL_REACH_SPEED_DP = 2350f
    /**
     * How far a flick at 1000 dp/s would go with the whole reach. Higher passes more cards, but a
     * reach the finger's speed cannot cover in the time below makes the cards race off after it.
     */
    const val REACH_AT_1000_DP = 420f
    /** How much more faster flicks get out of their speed; at 1 the reach is proportional to it. */
    const val REACH_EXPONENT = 1.4f
    /** Every move takes this long, plus some for every dp, up to a limit. Lower is snappier. */
    const val BASE_MS = 205f
    const val MS_PER_DP = 0.3f
    const val MAX_MS = 1100f
    /** Where the first or the last card stops a fast flick short. */
    const val MIN_MS = 100f
    /** From this speed on, a flick always moves on to a further card, and never back. */
    const val FLICK_SPEED_DP = 150f
    /** Dragging by this much of a card and letting go moves on to the next one; less falls back. */
    const val SHORT_DRAG_FRACTION = 0.15f
    /** Below this, moving cards look still, and a touch works on them as usual. */
    const val STILL_SPEED_DP = 120f
    /** Flicking again this soon after touching moving cards adds to the speed they had. */
    const val CARRY_ON_MS = 300L
    const val MAX_SPEED_DP = 6000f
}

/**
 * A move of the row by exactly [distance] dp, starting at the finger's [velocity] (dp/s) and coming
 * to rest there. It is one smooth curve: the speed has a single peak within the first third, and only
 * falls from there. It must never slow down and speed up again, which feels like a jerk at every
 * flick, nor linger at a middling speed, which feels sluggish: it darts off and stops.
 */
internal class TabStripFling(velocity: Float, private val distance: Float) {

    private val length = abs(distance)
    private val seconds: Float

    /** Speed at the start, relative to the average. */
    private val startSlope: Float

    init {
        // Speed away from the target cannot be kept.
        val speed = if (velocity * distance > 0f) abs(velocity) else 0f
        val usual = (TabStripTuning.BASE_MS + TabStripTuning.MS_PER_DP * length).coerceAtMost(TabStripTuning.MAX_MS)
        // Any longer at this speed, and it would overshoot and come back.
        val longest = if (speed > 0f) MAX_START_SLOPE * length / speed * 1000f else usual
        seconds = minOf(usual, longest).coerceAtLeast(TabStripTuning.MIN_MS) / 1000f
        startSlope = if (length > 0f) minOf(speed * seconds / length, MAX_START_SLOPE) else 0f
    }

    val durationMs: Int = (seconds * 1000f).toInt()

    /** How much of the distance is covered after [fraction] of the duration. */
    fun progress(fraction: Float): Float {
        if (length == 0f || fraction >= 1f) return 1f
        val left = 1f - fraction
        return 1f - left * left * left * (4f - startSlope - (3f - startSlope) * left)
    }

    /** Speed in dp/s, [elapsedMs] after the start. */
    fun speedAt(elapsedMs: Long): Float {
        val s = elapsedMs / 1000f / seconds
        if (s >= 1f) return 0f
        return length / seconds * (1f - s) * (1f - s) * (startSlope + (12f - 4f * startSlope) * s)
    }

    /** [speedAt] with the sign of the direction. */
    fun velocityAt(elapsedMs: Long): Float = if (distance < 0f) -speedAt(elapsedMs) else speedAt(elapsedMs)

    companion object {
        /** The steepest start at which the curve never turns back. */
        private const val MAX_START_SLOPE = 4f

        /**
         * Signed distance in dp a flick at [velocity] would like to go; it lands on a card near
         * there. 0 for a light one, which only goes on to the next card (see [TabStripSnap.landing]).
         */
        fun reach(velocity: Float): Float {
            val speed = abs(velocity)
            val share = (speed - TabStripTuning.ONE_CARD_SPEED_DP) /
                (TabStripTuning.FULL_REACH_SPEED_DP - TabStripTuning.ONE_CARD_SPEED_DP)
            val reach = TabStripTuning.REACH_AT_1000_DP * (speed / 1000f).pow(TabStripTuning.REACH_EXPONENT) *
                share.coerceIn(0f, 1f)
            return if (velocity < 0f) -reach else reach
        }

        /** Whether a flick that began [heldMs] ago on cards moving at [carried] goes on the same way. */
        fun carriesOn(velocity: Float, carried: Float, heldMs: Long): Boolean =
            velocity * carried > 0f && heldMs <= TabStripTuning.CARRY_ON_MS

        /**
         * The velocity of a flick that began [heldMs] ago on cards moving at [carried]. Flicking on
         * the same way speeds them up further, so that a few flicks get far.
         */
        fun carryOn(velocity: Float, carried: Float, heldMs: Long): Float {
            val total = if (carriesOn(velocity, carried, heldMs)) velocity + carried else velocity
            return total.coerceIn(-TabStripTuning.MAX_SPEED_DP, TabStripTuning.MAX_SPEED_DP)
        }
    }
}
