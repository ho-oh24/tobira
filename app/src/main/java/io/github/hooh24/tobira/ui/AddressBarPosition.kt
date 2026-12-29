package io.github.hooh24.tobira.ui

import androidx.annotation.StringRes
import io.github.hooh24.tobira.R

/** Where the address bar is (#138), however the screen is turned. [id] is stored, so it must not change. */
enum class AddressBarPosition(val id: String, @StringRes val label: Int) {
    BOTTOM("bottom", R.string.tab_bar_bottom),
    TOP("top", R.string.tab_bar_top),
    ;

    /** Whether a swipe on the bar goes to the page. */
    fun isSwipeToPage(dx: Float, dy: Float, threshold: Float): Boolean =
        TabBarRow.isSwipeUp(dx, if (this == TOP) -dy else dy, threshold)

    companion object {
        val DEFAULT = BOTTOM

        fun fromId(id: String?): AddressBarPosition = entries.find { it.id == id } ?: DEFAULT
    }
}
