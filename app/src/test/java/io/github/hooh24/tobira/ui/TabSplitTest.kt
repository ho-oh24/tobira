package io.github.hooh24.tobira.ui

import io.github.hooh24.tobira.ui.PaneSide.FIRST
import io.github.hooh24.tobira.ui.PaneSide.SECOND
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabSplitTest {
    private val split = TabSplit("a", "b", stacked = false)

    @Test
    fun droppedTabTakesTheSideItWasDroppedOn() {
        assertEquals(TabSplit("x", "y", stacked = true), TabSplit.of("x", "y", PaneDrop(true, FIRST)))
        assertEquals(TabSplit("y", "x", stacked = false), TabSplit.of("x", "y", PaneDrop(false, SECOND)))
    }

    @Test
    fun partnerIsTheOtherTab() {
        assertEquals("b", split.partnerOf("a"))
        assertEquals("a", split.partnerOf("b"))
        assertNull(split.partnerOf("c"))
    }

    @Test
    fun swappedTabsKeepTheirSizes() {
        assertEquals(TabSplit("b", "a", stacked = true, ratio = 0.75f), TabSplit("a", "b", stacked = true, ratio = 0.25f).swapped())
    }

    @Test
    fun draggedTabJoinsTheActiveOne() {
        assertEquals("a", TabSplit.partnerFor("c", "a", null, PaneDrop(false, FIRST)))
        assertNull("nothing else on the screen", TabSplit.partnerFor("a", "a", null, PaneDrop(false, FIRST)))
    }

    @Test
    fun thirdTabReplacesThePaneItWasDroppedOn() {
        assertEquals("b", TabSplit.partnerFor("c", "a", split, PaneDrop(false, FIRST)))
        assertEquals("a", TabSplit.partnerFor("c", "a", split, PaneDrop(false, SECOND)))
        assertEquals("the other way round, the active one stays", "b", TabSplit.partnerFor("c", "b", split, PaneDrop(true, FIRST)))
    }

    @Test
    fun tabOfTheSplitKeepsItsPartner() {
        assertEquals("b", TabSplit.partnerFor("a", "a", split, PaneDrop(true, SECOND)))
        assertEquals("a", TabSplit.partnerFor("b", "a", split, PaneDrop(false, FIRST)))
    }

    @Test
    fun panesFillTheAreaAroundTheDivider() {
        assertEquals(PaneBounds(0, 0, 25, 50), PaneGeometry.pane(110, 50, false, 0.25f, 10, FIRST))
        assertEquals(PaneBounds(35, 0, 110, 50), PaneGeometry.pane(110, 50, false, 0.25f, 10, SECOND))
        assertEquals(PaneBounds(0, 0, 50, 55), PaneGeometry.pane(50, 120, true, 0.5f, 10, FIRST))
        assertEquals(PaneBounds(0, 65, 50, 120), PaneGeometry.pane(50, 120, true, 0.5f, 10, SECOND))
    }

    @Test
    fun noNegativePaneWithoutRoom() {
        for (side in PaneSide.entries) {
            val pane = PaneGeometry.pane(4, 4, true, 0.5f, 10, side)
            assertEquals(0, pane.height)
        }
    }

    @Test
    fun dropGoesToTheNearestEdge() {
        assertEquals(PaneDrop(false, FIRST), PaneGeometry.dropAt(10f, 100f, 100, 200))
        assertEquals(PaneDrop(false, SECOND), PaneGeometry.dropAt(90f, 100f, 100, 200))
        assertEquals(PaneDrop(true, FIRST), PaneGeometry.dropAt(50f, 10f, 100, 200))
        assertEquals(PaneDrop(true, SECOND), PaneGeometry.dropAt(50f, 190f, 100, 200))
        assertNull("over the bars", PaneGeometry.dropAt(50f, 201f, 100, 200))
        assertNull(PaneGeometry.dropAt(0f, 0f, 0, 0))
    }

    @Test
    fun dividerAtAnEndClosesThatPane() {
        assertEquals(FIRST, PaneGeometry.closedBy(0.05f))
        assertEquals(SECOND, PaneGeometry.closedBy(0.95f))
        assertNull(PaneGeometry.closedBy(0.15f))
    }
}
