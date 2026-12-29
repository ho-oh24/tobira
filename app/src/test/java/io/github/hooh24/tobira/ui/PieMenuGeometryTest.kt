package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PieMenuGeometryTest {

    private val phone = PieMenuGeometry.Bounds(6f, 40f, 405f, 860f)

    private fun layout(count: Int, x: Float, y: Float, bounds: PieMenuGeometry.Bounds = phone) =
        PieMenuGeometry.layout(count, x, y, bounds, ITEM, GAP, 100f, 260f)

    @Test
    fun fullCircleStartsAtTopAndGoesClockwise() {
        val angles = layout(4, 200f, 450f)!!.angles
        assertEquals(listOf(-90f, 0f, 90f, 180f), angles)
        assertEquals(0, PieMenuGeometry.itemAt(0f, -50f, angles, DEAD))
        assertEquals(1, PieMenuGeometry.itemAt(50f, 0f, angles, DEAD))
        assertEquals(2, PieMenuGeometry.itemAt(0f, 50f, angles, DEAD))
        // Both sides of the -180/180 seam.
        assertEquals(3, PieMenuGeometry.itemAt(-50f, 1f, angles, DEAD))
        assertEquals(3, PieMenuGeometry.itemAt(-50f, -1f, angles, DEAD))
    }

    @Test
    fun centreSelectsNothingAndBeyondTheRingStillSelects() {
        val angles = layout(3, 200f, 450f)!!.angles
        assertNull(PieMenuGeometry.itemAt(0f, 0f, angles, DEAD))
        assertNull(PieMenuGeometry.itemAt(0f, -35f, angles, DEAD))
        assertEquals(0, PieMenuGeometry.itemAt(0f, -600f, angles, DEAD))
    }

    @Test
    fun everyDirectionOfAFullCircleSelects() {
        for (count in 2..5) {
            val angles = layout(count, 200f, 450f)!!.angles
            for (degree in 0 until 360) {
                val dx = PieMenuGeometry.offsetX(80f, degree.toFloat())
                val dy = PieMenuGeometry.offsetY(80f, degree.toFloat())
                assertNotNull("$count items, $degree", PieMenuGeometry.itemAt(dx, dy, angles, DEAD))
            }
        }
    }

    @Test
    fun itemsStayOnScreenApartAndReachableFromAnywhere() {
        for (count in 2..5) {
            for (x in 0..411 step 10) {
                for (y in 40..860 step 20) {
                    val layout = layout(count, x.toFloat(), y.toFloat())
                    assertNotNull("$count items at $x,$y", layout)
                    val offsets = layout!!.angles.map {
                        PieMenuGeometry.offsetX(layout.radius, it) to PieMenuGeometry.offsetY(layout.radius, it)
                    }
                    offsets.forEachIndexed { i, (dx, dy) ->
                        val where = "$count items at $x,$y: item $i"
                        assertTrue(where, x + dx - ITEM >= phone.left - 1f && x + dx + ITEM <= phone.right + 1f)
                        assertTrue(where, y + dy - ITEM >= phone.top - 1f && y + dy + ITEM <= phone.bottom + 1f)
                        assertEquals(where, i, PieMenuGeometry.itemAt(dx, dy, layout.angles, DEAD))
                        for ((ox, oy) in offsets.drop(i + 1)) {
                            assertTrue(where, hypot(dx - ox, dy - oy) >= 2 * ITEM + GAP - 0.5f)
                        }
                    }
                }
            }
        }
    }

    /** An image inside a link (#117): with the smaller items the pie fits wherever the finger is. */
    @Test
    fun sevenSmallItemsFitAnywhereOnASmallPhone() {
        val small = PieMenuGeometry.Bounds(6f, 40f, 354f, 610f)
        for (count in 6..7) {
            for (x in 0..360 step 10) {
                for (y in 40..610 step 10) {
                    val where = "$count items at $x,$y"
                    val layout = PieMenuGeometry.layout(count, x.toFloat(), y.toFloat(), small, 28f, 2f, 100f, 300f)
                    assertNotNull(where, layout)
                    val offsets = layout!!.angles.map {
                        PieMenuGeometry.offsetX(layout.radius, it) to PieMenuGeometry.offsetY(layout.radius, it)
                    }
                    offsets.forEachIndexed { i, (dx, dy) ->
                        assertTrue(where, x + dx - 28f >= small.left - 1f && x + dx + 28f <= small.right + 1f)
                        assertTrue(where, y + dy - 28f >= small.top - 1f && y + dy + 28f <= small.bottom + 1f)
                        assertEquals(where, i, PieMenuGeometry.itemAt(dx, dy, layout.angles, DEAD))
                        for ((ox, oy) in offsets.drop(i + 1)) {
                            assertTrue(where, hypot(dx - ox, dy - oy) >= 2 * 28f + 2f - 0.5f)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun firstItemStaysAboveTheFingerAtBothSides() {
        for (x in listOf(20f, 390f)) {
            val layout = layout(5, x, 450f)!!
            assertTrue(PieMenuGeometry.offsetY(layout.radius, layout.angles[0]) < 0f)
        }
    }

    /** The home button (#105): 38dp wide with two more like it to its right, in a 44dp bar. */
    @Test
    fun homeButtonMenuKeepsItsOrderWhereverTheFingerIs() {
        for (width in listOf(320, 360, 393, 412, 600, 900)) {
            val height = if (width >= 900) 412f else 800f
            val bounds = PieMenuGeometry.Bounds(6f, 40f, width - 6f, height - 6f)
            for (count in 2..5) {
                for (x in width - 118..width - 80 step 2) {
                    for (y in height.toInt() - 41..height.toInt() - 3 step 2) {
                        val where = "$count items at $x,$y of $width"
                        val layout = SIZES.firstNotNullOfOrNull { (item, gap, max) ->
                            PieMenuGeometry.layout(
                                count, x.toFloat(), y.toFloat(), bounds, item, gap, 100f, max, fanInOrder = true,
                            )
                        }
                        assertNotNull(where, layout)
                        val xs = layout!!.angles.map { PieMenuGeometry.offsetX(layout.radius, it) }
                        assertEquals(where, xs.sorted(), xs)
                        assertTrue(where, layout.angles.all { PieMenuGeometry.offsetY(layout.radius, it) < 1f })
                    }
                }
            }
        }
    }

    /** The same with the address bar at the top (#138), below the status bar or a tab bar. */
    @Test
    fun homeButtonMenuOpensDownwardsInTheSameOrder() {
        for (width in listOf(320, 360, 393, 412, 600, 900)) {
            val height = if (width >= 900) 412f else 800f
            val bounds = PieMenuGeometry.Bounds(6f, 40f, width - 6f, height - 6f)
            for (count in 2..5) {
                for (x in width - 118..width - 80 step 2) {
                    for (y in listOf(37..75, 70..108).flatten()) {
                        val where = "$count items at $x,$y of $width"
                        val layout = SIZES.firstNotNullOfOrNull { (item, gap, max) ->
                            PieMenuGeometry.layout(
                                count, x.toFloat(), y.toFloat(), bounds, item, gap, 100f, max, fanInOrder = true,
                            )
                        }
                        assertNotNull(where, layout)
                        val xs = layout!!.angles.map { PieMenuGeometry.offsetX(layout.radius, it) }
                        assertTrue(where, xs.first() < xs.last())
                        assertTrue(where, layout.angles.sumOf { PieMenuGeometry.offsetY(1f, it).toDouble() } > 0)
                    }
                }
            }
        }
    }

    @Test
    fun slidingOffTheOpenSideOfAFanSelectsNothing() {
        val angles = layout(3, 6f, 450f)!!.angles
        assertNull(PieMenuGeometry.itemAt(-80f, 0f, angles, DEAD))
    }

    @Test
    fun tooSmallWindowHasNoLayout() {
        assertNull(layout(5, 75f, 75f, PieMenuGeometry.Bounds(0f, 0f, 150f, 150f)))
    }

    private companion object {
        const val ITEM = 34f
        const val GAP = 6f
        const val DEAD = 36f

        /** Item radius, gap and largest ring of both sizes in PieMenu. */
        val SIZES = listOf(Triple(34f, 6f, 260f), Triple(28f, 2f, 300f))
    }
}
