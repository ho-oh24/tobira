package io.github.hooh24.tobira.pdf

/** A place in the document that means the same at every width: [fraction] of the way down [page]. */
data class PdfAnchor(val page: Int, val fraction: Double)

/**
 * Where the pages of a PDF (#116) sit in one column at zoom 1, each as wide as the view.
 *
 * [sizes] holds width and height of each page in turn. A 0 stands for a page not measured yet, which
 * gets the shape of the page before it. Distances are doubles: floats lose whole pixels in documents
 * of thousands of pages.
 */
class PdfPageLayout(val width: Int, private val gap: Int, sizes: IntArray) {

    val pageCount: Int = sizes.size / 2
    private val tops = DoubleArray(pageCount)
    private val heights = DoubleArray(pageCount)
    val totalHeight: Double

    init {
        var ratio = (0 until pageCount).firstOrNull { sizes[it * 2] > 0 && sizes[it * 2 + 1] > 0 }
            ?.let { sizes[it * 2 + 1].toDouble() / sizes[it * 2] }
            ?: DEFAULT_RATIO
        var y = 0.0
        for (page in 0 until pageCount) {
            val pageWidth = sizes[page * 2]
            val pageHeight = sizes[page * 2 + 1]
            if (pageWidth > 0 && pageHeight > 0) ratio = pageHeight.toDouble() / pageWidth
            tops[page] = y
            heights[page] = (width * ratio).coerceAtLeast(1.0)
            y += heights[page] + gap
        }
        totalHeight = (y - gap).coerceAtLeast(0.0)
    }

    fun top(page: Int): Double = tops[page]

    fun height(page: Int): Double = heights[page]

    /** The page at [y]; the gap below a page belongs to it. */
    fun pageAt(y: Double): Int {
        val found = tops.binarySearch(y)
        val page = if (found >= 0) found else -found - 2
        return page.coerceIn(0, pageCount - 1)
    }

    fun pagesBetween(top: Double, bottom: Double): IntRange = pageAt(top)..pageAt(bottom)

    fun anchorAt(y: Double): PdfAnchor {
        val page = pageAt(y)
        return PdfAnchor(page, (y - tops[page]) / heights[page])
    }

    fun offsetOf(anchor: PdfAnchor): Double {
        val page = anchor.page.coerceIn(0, pageCount - 1)
        return tops[page] + heights[page] * anchor.fraction
    }

    private companion object {
        /** A4 upright. */
        const val DEFAULT_RATIO = 1.414
    }
}
