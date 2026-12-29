package io.github.hooh24.tobira.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Geometry of the image pie menu (#44). Angles are in degrees, clockwise on screen from the
 * right (y grows downwards), so -90 is up.
 */
internal object PieMenuGeometry {

    data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** Item i sits [radius] away from the centre at `angles[i]`. */
    data class Layout(val radius: Float, val angles: List<Float>)

    /**
     * Places [count] round items around ([cx], [cy]): a full circle with the first item on top,
     * or, near an edge, a fan over the directions where items stay inside [bounds]. The centre
     * always stays under the finger. The radius grows from [baseRadius] until items do not
     * overlap; null when they cannot fit within [maxRadius].
     *
     * In a fan, items are as near their full-circle places as possible, so which one is at its end
     * depends on where the finger is. With [fanInOrder] the first item always is, at the left end
     * of a fan above or below the finger (#138): the places can be learned (#105).
     */
    fun layout(
        count: Int,
        cx: Float,
        cy: Float,
        bounds: Bounds,
        itemRadius: Float,
        gap: Float,
        baseRadius: Float,
        maxRadius: Float,
        fanInOrder: Boolean = false,
    ): Layout? {
        if (count <= 0) return null
        val ideal = List(count) { UP + 360f / count * it }
        var radius = baseRadius
        while (radius <= maxRadius) {
            val currentRadius = radius
            val fits = BooleanArray(360) { degree ->
                val x = cx + offsetX(currentRadius, degree.toFloat())
                val y = cy + offsetY(currentRadius, degree.toFloat())
                x - itemRadius >= bounds.left && x + itemRadius <= bounds.right &&
                    y - itemRadius >= bounds.top && y + itemRadius <= bounds.bottom
            }
            val slots = slots(fits, ideal, radius, minDistance = 2f * itemRadius + gap)
            if (slots != null) return Layout(radius, if (fanInOrder) fromTheLeft(slots, fits) else closestRotation(slots, ideal))
            radius += baseRadius * RADIUS_STEP
        }
        return null
    }

    /** The item in the direction of ([dx], [dy]) from the centre, or null in the dead zone. */
    fun itemAt(dx: Float, dy: Float, angles: List<Float>, deadZone: Float): Int? {
        if (angles.isEmpty() || hypot(dx, dy) < deadZone) return null
        val angle = toDegrees(atan2(dy, dx))
        val index = angles.indices.minBy { angleDistance(angles[it], angle) }
        // Past the ends of a fan, only directions still near an item count.
        val spacing = angles.indices
            .filter { it != index }
            .minOfOrNull { angleDistance(angles[it], angles[index]) } ?: 0f
        val tolerance = max(MIN_TOLERANCE, spacing / 2f + ROUNDING)
        return index.takeIf { angleDistance(angles[index], angle) <= tolerance }
    }

    fun offsetX(radius: Float, angle: Float): Float = radius * cos(toRadians(angle))

    fun offsetY(radius: Float, angle: Float): Float = radius * sin(toRadians(angle))

    /** Evenly spaced angles within the directions that fit, or null if items would overlap. */
    private fun slots(
        fits: BooleanArray,
        ideal: List<Float>,
        radius: Float,
        minDistance: Float,
    ): List<Float>? {
        val count = ideal.size
        if (fits.all { it }) {
            return ideal.takeIf { count == 1 || chord(radius, 360f / count) >= minDistance }
        }
        val (start, length) = longestArc(fits) ?: return null
        if (count == 1) return listOf(start + length / 2f)
        val step = min(length.toFloat() / (count - 1), 360f / count)
        if (chord(radius, step) < minDistance) return null
        val first = start + (length - step * (count - 1)) / 2f
        return List(count) { first + step * it }
    }

    private fun chord(radius: Float, degrees: Float): Float = 2f * radius * sin(toRadians(degrees / 2f))

    /** Start and length in degrees of the longest run of true, wrapping around. */
    private fun longestArc(fits: BooleanArray): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        for (start in fits.indices) {
            if (!fits[start] || fits[(start + fits.size - 1) % fits.size]) continue
            var length = 0
            while (fits[(start + length + 1) % fits.size]) length++
            if (best == null || length > best.second) best = start to length
        }
        return best
    }

    /** Clockwise is from the left above the centre, but from the right below it. */
    private fun fromTheLeft(slots: List<Float>, fits: BooleanArray): List<Float> {
        val isBelow = offsetY(1f, (slots.first() + slots.last()) / 2f) > 0f
        return if (isBelow && !fits.all { it }) slots.reversed() else slots
    }

    /** Keeps the clockwise order, turned so items are as near their full-circle places as possible. */
    private fun closestRotation(slots: List<Float>, ideal: List<Float>): List<Float> =
        slots.indices
            .map { shift -> List(slots.size) { slots[(it + shift) % slots.size] } }
            .minBy { angles ->
                angles.indices.sumOf { i ->
                    val distance = angleDistance(angles[i], ideal[i]).toDouble()
                    distance * distance
                }
            }

    private fun angleDistance(a: Float, b: Float): Float {
        val d = abs(a - b) % 360f
        return min(d, 360f - d)
    }

    private fun toRadians(degrees: Float): Float = (degrees * PI / 180.0).toFloat()

    private fun toDegrees(radians: Float): Float = (radians * 180.0 / PI).toFloat()

    private const val UP = -90f
    private const val RADIUS_STEP = 0.04f
    private const val MIN_TOLERANCE = 45f
    private const val ROUNDING = 0.01f
}
