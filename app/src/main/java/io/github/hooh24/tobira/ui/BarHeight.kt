package io.github.hooh24.tobira.ui

/** Heights in dp a bar can have (#162). */
class BarHeight(val min: Int, val max: Int, val default: Int) {

    fun coerce(heightDp: Int): Int = heightDp.coerceIn(min, max)

    /** The nearest height that can be chosen; a restored backup may have any. */
    fun onStep(heightDp: Int): Int = min + (coerce(heightDp) - min + STEP / 2) / STEP * STEP

    companion object {
        const val STEP = 2

        /** With the bar above or below the page. */
        val TAB_BAR = BarHeight(min = 24, max = 56, default = 32)
        val ADDRESS_BAR = BarHeight(min = 36, max = 72, default = 44)

        /** Beside the page a tab bar is that much wider or narrower instead. */
        fun sideWidth(defaultPx: Int, tabBarDp: Int): Int = defaultPx * tabBarDp / TAB_BAR.default

        /** Of the URL field in an address bar; a low bar has less space around it. */
        fun urlField(addressBarDp: Int): Int =
            if (addressBarDp < ADDRESS_BAR.default) minOf(34, addressBarDp - 4) else addressBarDp - 10
    }
}
