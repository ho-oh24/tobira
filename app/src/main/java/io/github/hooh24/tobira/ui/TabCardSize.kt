package io.github.hooh24.tobira.ui

/** Size in px of a tab card's picture (#103). */
internal data class TabCardSize(val width: Int, val imageHeight: Int) {
    companion object {
        private const val WIDTH_FRACTION = 0.75f

        /**
         * A scaled-down page, large enough to recognize while the neighbours still show. Where
         * [maxImageHeight] does not allow that, it gets narrower, but not below [minWidth].
         */
        fun fit(pageWidth: Int, pageHeight: Int, maxImageHeight: Int, minWidth: Int): TabCardSize {
            val width = (pageWidth * WIDTH_FRACTION).toInt().coerceAtLeast(1)
            val height = (width.toLong() * pageHeight / pageWidth.coerceAtLeast(1)).toInt()
            if (height <= maxImageHeight) return TabCardSize(width, height.coerceAtLeast(1))
            val limited = maxImageHeight.coerceAtLeast(1)
            val narrower = (limited.toLong() * pageWidth / pageHeight).toInt()
            return TabCardSize(narrower.coerceIn(minOf(minWidth, width), width), limited)
        }
    }
}
