package io.github.hooh24.tobira.media

import org.junit.Assert.assertEquals
import org.junit.Test

class UntrackedPlayersTest {
    private val players = UntrackedPlayers<String>(maxPerTab = 3)

    private fun play(vararg frames: String, tab: String = "a") =
        frames.forEach { players.onReport(tab, it, isPlaying = true) }

    @Test
    fun fullTabForgetsTheOldestFrame() {
        play("1", "2", "3", "4")
        assertEquals(listOf("2", "3", "4"), players.framesOf("a"))
    }

    @Test
    fun framesStillReportingOutliveRemovedOnes() {
        play("live", "removed1", "removed2")
        play("live")
        play("new1", "new2")
        assertEquals(listOf("live", "new1", "new2"), players.framesOf("a"))
    }

    @Test
    fun reportingAgainTakesNoFurtherRoom() {
        play("1", "2", "3", "3", "1")
        assertEquals(listOf("2", "3", "1"), players.framesOf("a"))
    }

    @Test
    fun limitIsPerTab() {
        play("b1", tab = "b")
        play("1", "2", "3", "4")
        assertEquals(listOf("b1"), players.framesOf("b"))
    }

    @Test
    fun stoppedFramesAndDroppedTabsAreForgotten() {
        play("1", "2")
        play("b1", tab = "b")
        players.onReport("a", "1", isPlaying = false)
        assertEquals(listOf("2"), players.framesOf("a"))
        players.dropTab("a")
        assertEquals(emptyList<String>(), players.framesOf("a"))
        assertEquals(listOf("b1"), players.framesOf("b"))
    }
}
