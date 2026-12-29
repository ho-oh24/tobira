package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class BannerAbovePanelTest {
    private fun top(panelTop: Int) =
        BannerAbovePanel.topFor(panelTop = panelTop, bannerHeight = 50, gap = 10, lowestBottom = 990)

    @Test
    fun sitsRightAboveThePanel() = assertEquals(440, top(500))

    @Test
    fun staysOnThePageWhileThePanelIsGone() = assertEquals(940, top(1200))

    @Test
    fun neverLeavesTheScreen() = assertEquals(0, top(40))
}
