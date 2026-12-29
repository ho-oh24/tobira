package io.github.hooh24.tobira.ui

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Sizes in the pie menu editor (#121): a full circle, however small the screen. */
internal object PieMenuEditorGeometry {

    /** Items of [itemRadius] with their centres [ringRadius] away from the centre of the ring. */
    data class Ring(val ringRadius: Float, val itemRadius: Float)

    /**
     * The ring for [count] items: as in the pie menu while there is room, smaller otherwise. The
     * items stay within [available] of the centre, and [gap] apart from each other and from the
     * button of [centerRadius] in the middle.
     */
    fun ring(
        count: Int,
        available: Float,
        maxItemRadius: Float,
        baseRingRadius: Float,
        centerRadius: Float,
        gap: Float,
    ): Ring {
        // Centres of neighbours are 2 * ring * halfStep apart.
        val halfStep = if (count > 1) sin(PI / count).toFloat() else 1f
        val nextToEachOther = (available - gap / (2f * halfStep)) / (1f + 1f / halfStep)
        val aroundTheButton = (available - centerRadius - gap) / 2f
        val itemRadius = minOf(maxItemRadius, nextToEachOther, aroundTheButton).coerceAtLeast(1f)
        val needed = max((2f * itemRadius + gap) / (2f * halfStep), centerRadius + gap + itemRadius)
        return Ring(min(max(baseRingRadius, needed), max(available - itemRadius, needed)), itemRadius)
    }

    /** Clockwise from the top, like the pie menu away from the edges of the screen. */
    fun angles(count: Int): List<Float> = List(count) { -90f + 360f / count * it }
}
