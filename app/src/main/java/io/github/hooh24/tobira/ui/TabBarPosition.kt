package io.github.hooh24.tobira.ui

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.recyclerview.widget.ItemTouchHelper
import io.github.hooh24.tobira.R

/**
 * Where the tab bar is (#107), chosen separately for an upright and a sideways screen: in a row
 * (#107), as a column beside the page (#102), or nowhere (#108). [id] is stored, so it must not change.
 */
enum class TabBarPosition(val id: String, @StringRes val label: Int) {
    BOTTOM("bottom", R.string.tab_bar_bottom),
    TOP("top", R.string.tab_bar_top),
    LEFT("left", R.string.tab_bar_left),
    RIGHT("right", R.string.tab_bar_right),
    HIDDEN("hidden", R.string.tab_bar_hidden),
    ;

    /** The tabs are stacked in a column. */
    val isSide: Boolean get() = this == LEFT || this == RIGHT

    /** [ItemTouchHelper] directions a held tab moves in within the bar (#57). */
    val moveDirections: Int
        get() = if (isSide) ItemTouchHelper.UP or ItemTouchHelper.DOWN else ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT

    /** The way off the screen, in which swiping a tab closes it (#49). At the sides that would be the back gesture. */
    val closeDirection: Int
        get() = when (this) {
            BOTTOM -> ItemTouchHelper.DOWN
            TOP -> ItemTouchHelper.UP
            LEFT, RIGHT, HIDDEN -> 0
        }

    /** Whether a swipe on the bar goes to the page, which opens the tab list (#114). Never at the sides. */
    fun isSwipeToPage(dx: Float, dy: Float, threshold: Float): Boolean = when (this) {
        BOTTOM -> TabBarRow.isSwipeUp(dx, dy, threshold)
        TOP -> TabBarRow.isSwipeUp(dx, -dy, threshold)
        LEFT, RIGHT, HIDDEN -> false
    }

    /** Whether a point in a bar of this size is more than [margin] outside it, on the page's side (#100). */
    fun isOverPage(x: Float, y: Float, width: Int, height: Int, margin: Float): Boolean = when (this) {
        BOTTOM -> y < -margin
        TOP -> y > height + margin
        LEFT -> x > width + margin
        RIGHT -> x < -margin
        HIDDEN -> false
    }

    companion object {
        val DEFAULT = BOTTOM

        fun fromId(id: String?): TabBarPosition = entries.find { it.id == id } ?: DEFAULT

        /** The one of the two that is for [orientation], a [Configuration.orientation]. */
        fun forOrientation(orientation: Int, portrait: TabBarPosition, landscape: TabBarPosition): TabBarPosition =
            if (orientation == Configuration.ORIENTATION_LANDSCAPE) landscape else portrait
    }
}
