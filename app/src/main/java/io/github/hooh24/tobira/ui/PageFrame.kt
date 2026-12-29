package io.github.hooh24.tobira.ui

import kotlin.math.roundToInt

/**
 * The place of the page among the bars (#138), in pixels: [whole] is what it has without them, and
 * the others are what they take away from it. "hidden" goes from 0, all bars in place, to 1.
 */
internal class PageFrame(
    val whole: PaneBounds,
    private val top: Int = 0,
    private val bottom: Int = 0,
    private val left: Int = 0,
    private val right: Int = 0,
) {
    val betweenBars: PaneBounds = visible(0f)

    /** What the bars leave of it on their way. */
    fun visible(hidden: Float): PaneBounds {
        val shown = 1f - hidden
        val x = whole.left + (left * shown).roundToInt()
        val y = whole.top + (top * shown).roundToInt()
        return PaneBounds(
            left = x,
            top = y,
            right = (whole.right - (right * shown).roundToInt()).coerceAtLeast(x),
            bottom = (whole.bottom - (bottom * shown).roundToInt()).coerceAtLeast(y),
        )
    }

    /**
     * How far a page as large as [whole] is moved to the right and down, so that it starts next to
     * the bars wherever they are; its far ends are out of sight.
     */
    fun shiftX(hidden: Float): Int = visible(hidden).left - whole.left
    fun shiftY(hidden: Float): Int = visible(hidden).top - whole.top
}
