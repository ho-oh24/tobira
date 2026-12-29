package io.github.hooh24.tobira.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfPageLayoutTest {

    // Heights 200, 50, 100 at tops 0, 210, 270.
    private val layout = PdfPageLayout(100, 10, intArrayOf(50, 100, 200, 100, 30, 30))

    @Test
    fun `pages fill the width and follow each other`() {
        assertEquals(listOf(0.0, 210.0, 270.0), (0..2).map(layout::top))
        assertEquals(listOf(200.0, 50.0, 100.0), (0..2).map(layout::height))
        assertEquals(370.0, layout.totalHeight, 0.0)
    }

    @Test
    fun `finds the pages on the screen`() {
        assertEquals(0, layout.pageAt(-5.0))
        assertEquals(0, layout.pageAt(205.0))
        assertEquals(1, layout.pageAt(210.0))
        assertEquals(2, layout.pageAt(9999.0))
        assertEquals(0..2, layout.pagesBetween(100.0, 300.0))
    }

    @Test
    fun `an anchor survives a new width`() {
        val anchor = layout.anchorAt(235.0)
        assertEquals(PdfAnchor(1, 0.5), anchor)
        val wide = PdfPageLayout(200, 10, intArrayOf(50, 100, 200, 100, 30, 30))
        assertEquals(410.0 + 50.0, wide.offsetOf(anchor), 0.0)
        assertEquals(PdfAnchor(0, 0.0), PdfPageLayout(200, 10, intArrayOf(1, 1)).anchorAt(0.0))
    }

    @Test
    fun `pages not measured yet take the shape of the one before`() {
        val partial = PdfPageLayout(100, 0, intArrayOf(0, 0, 100, 300, 0, 0))
        assertEquals(listOf(300.0, 300.0, 300.0), (0..2).map(partial::height))
    }

    @Test
    fun `stays exact in very long documents`() {
        val pages = 20_000
        val long = PdfPageLayout(1080, 24, IntArray(pages * 2) { if (it % 2 == 0) 595 else 842 })
        val last = pages - 1
        assertEquals(last, long.pageAt(long.top(last)))
        assertEquals(last - 1, long.pageAt(long.top(last) - 0.5))
    }
}
