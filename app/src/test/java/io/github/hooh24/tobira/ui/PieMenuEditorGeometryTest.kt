package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PieMenuEditorGeometryTest {
    private fun ring(count: Int, available: Float) = PieMenuEditorGeometry.ring(
        count, available, maxItemRadius = 34f, baseRingRadius = 100f, centerRadius = 24f, gap = 8f,
    )

    @Test
    fun looksLikeThePieMenuOnAPhone() {
        for (count in 1..7) assertEquals(PieMenuEditorGeometry.Ring(100f, 34f), ring(count, available = 150f))
    }

    @Test
    fun nothingOverlapsOrLeavesTheScreen() {
        for (count in 1..12) for (available in 70..400 step 10) {
            val ring = ring(count, available.toFloat())
            val what = "$count in $available: $ring"
            assertTrue(what, ring.ringRadius + ring.itemRadius <= available + 0.01f)
            assertTrue(what, ring.ringRadius - ring.itemRadius >= 24f + 8f - 0.01f)
            val centers = PieMenuEditorGeometry.angles(count).map {
                PieMenuGeometry.offsetX(ring.ringRadius, it) to PieMenuGeometry.offsetY(ring.ringRadius, it)
            }
            for (i in centers.indices) for (j in 0 until i) {
                val distance = hypot(centers[i].first - centers[j].first, centers[i].second - centers[j].second)
                assertTrue(what, distance >= 2 * ring.itemRadius + 8f - 0.01f)
            }
        }
    }

    @Test
    fun sevenItemsStayEasyToHitInLandscape() {
        // 360dp high, less the status bar, the header and the tabs.
        assertTrue(ring(7, available = 108f).itemRadius >= 24f)
    }

    @Test
    fun everyDirectionBelongsToTheNearestSlot() {
        for (count in 2..7) {
            val angles = PieMenuEditorGeometry.angles(count)
            assertEquals(-90f, angles.first())
            for (index in 0 until count) for (shift in listOf(-0.49f, 0f, 0.49f)) {
                val angle = angles[index] + shift * 360f / count
                val dx = PieMenuGeometry.offsetX(80f, angle)
                val dy = PieMenuGeometry.offsetY(80f, angle)
                assertEquals(index, PieMenuGeometry.itemAt(dx, dy, angles, deadZone = 36f))
            }
        }
    }
}
