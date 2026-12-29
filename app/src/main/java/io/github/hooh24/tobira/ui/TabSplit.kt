package io.github.hooh24.tobira.ui

import kotlin.math.roundToInt

/** Half of a split page area (#100): the left or upper one, or the right or lower one. */
enum class PaneSide {
    FIRST,
    SECOND,
    ;

    val opposite: PaneSide get() = if (this == FIRST) SECOND else FIRST
}

/** Where a tab dropped on the page goes: [side] of two panes, one above the other if [stacked]. */
data class PaneDrop(val stacked: Boolean, val side: PaneSide)

/**
 * Two tabs that share the page area (#100). They do while either of them is the active tab; any
 * other tab has the area to itself.
 */
data class TabSplit(
    val firstId: String,
    val secondId: String,
    /** One above the other rather than side by side. */
    val stacked: Boolean,
    /** Share of the area the first pane has. */
    val ratio: Float = 0.5f,
) {
    fun sideOf(tabId: String): PaneSide? = when (tabId) {
        firstId -> PaneSide.FIRST
        secondId -> PaneSide.SECOND
        else -> null
    }

    fun idAt(side: PaneSide): String = if (side == PaneSide.FIRST) firstId else secondId

    /** The tab next to [tabId], or null if that one is not part of the split. */
    fun partnerOf(tabId: String): String? = sideOf(tabId)?.let { idAt(it.opposite) }

    /** The tabs change places, each keeping its size. */
    fun swapped(): TabSplit = copy(firstId = secondId, secondId = firstId, ratio = 1f - ratio)

    companion object {
        /** [draggedId] in the pane it was dropped on, [partnerId] in the other one. */
        fun of(draggedId: String, partnerId: String, drop: PaneDrop): TabSplit =
            if (drop.side == PaneSide.FIRST) {
                TabSplit(draggedId, partnerId, drop.stacked)
            } else {
                TabSplit(partnerId, draggedId, drop.stacked)
            }

        /**
         * The tab on the screen that stays next to [draggedId], or null if there is none because
         * [draggedId] has the page area to itself. [shown] is the split on the screen, if any.
         */
        fun partnerFor(draggedId: String, activeId: String?, shown: TabSplit?, drop: PaneDrop): String? {
            if (shown != null) {
                shown.partnerOf(draggedId)?.let { return it }
                // A third tab replaces the one it was dropped on.
                if (shown.stacked == drop.stacked) return shown.idAt(drop.side.opposite)
            }
            return activeId.takeIf { it != draggedId }
        }
    }
}

/** Pixel bounds within the page area. */
data class PaneBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/** Sizes and hit areas of the panes (#100). */
object PaneGeometry {
    const val MIN_RATIO = 0.2f

    /** Letting go of the divider this close to an end closes the pane there. */
    const val CLOSE_RATIO = 0.1f

    fun pane(width: Int, height: Int, stacked: Boolean, ratio: Float, divider: Int, side: PaneSide): PaneBounds {
        val length = if (stacked) height else width
        val room = (length - divider).coerceAtLeast(0)
        val firstEnd = (room * ratio).roundToInt()
        val start = if (side == PaneSide.FIRST) 0 else minOf(firstEnd + divider, length)
        val end = if (side == PaneSide.FIRST) firstEnd else length
        return if (stacked) PaneBounds(0, start, width, end) else PaneBounds(start, 0, end, height)
    }

    /** The pane that letting go of the divider at [position] (0..1) closes, if any. */
    fun closedBy(position: Float): PaneSide? = when {
        position < CLOSE_RATIO -> PaneSide.FIRST
        position > 1f - CLOSE_RATIO -> PaneSide.SECOND
        else -> null
    }

    /** What dropping a tab at this point does: it goes to the nearest edge. Null outside the area. */
    fun dropAt(x: Float, y: Float, width: Int, height: Int): PaneDrop? {
        if (width <= 0 || height <= 0) return null
        val fromLeft = x / width
        val fromTop = y / height
        if (fromLeft !in 0f..1f || fromTop !in 0f..1f) return null
        val sideways = minOf(fromLeft, 1f - fromLeft)
        val upright = minOf(fromTop, 1f - fromTop)
        val stacked = upright < sideways
        val position = if (stacked) fromTop else fromLeft
        return PaneDrop(stacked, if (position < 0.5f) PaneSide.FIRST else PaneSide.SECOND)
    }
}
