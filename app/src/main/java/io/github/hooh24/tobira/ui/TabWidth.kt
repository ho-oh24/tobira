package io.github.hooh24.tobira.ui

/** Width in dp of a tab in a tab bar above or below the page (#146). */
object TabWidth {
    /** Just the icon with some space to hit it. */
    const val MIN = 40
    const val MAX = 240
    const val DEFAULT = 148
    const val STEP = 4

    /** Narrower, a title and a close button leave no room for each other. */
    private const val MIN_WITH_TITLE = 80

    fun coerce(widthDp: Int): Int = widthDp.coerceIn(MIN, MAX)

    /** The nearest width that can be chosen; a restored backup may have any. */
    fun onStep(widthDp: Int): Int = MIN + (coerce(widthDp) - MIN + STEP / 2) / STEP * STEP

    fun isIconOnly(widthDp: Int): Boolean = widthDp < MIN_WITH_TITLE
}
