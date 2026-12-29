package io.github.hooh24.tobira.media

import io.github.hooh24.tobira.media.MediaReport.State
import io.github.hooh24.tobira.media.MediaTracker.FrameKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTrackerTest {
    private val tracker = MediaTracker()
    private val a = FrameKey("a", "main")
    private val aFrame = FrameKey("a", "iframe")
    private val b = FrameKey("b", "main")
    private val playing = MediaReport(State.PLAYING)
    private val paused = MediaReport(State.PAUSED)
    private val gone = MediaReport(State.GONE)

    private fun report(key: FrameKey, report: MediaReport, now: Long = 0, shown: Boolean = true) =
        tracker.onReport(key, report, mayStart = shown, now = now)

    @Test
    fun followsThePlayerThatStartedLast() {
        report(a, playing, 0)
        report(b, playing, 1)
        assertEquals(b, tracker.currentKey)
        // Only a report that it is still going.
        report(a, playing, 2)
        assertEquals(b, tracker.currentKey)
        report(b, paused, 3)
        assertEquals(a, tracker.currentKey)
    }

    @Test
    fun pausedPlayerStaysUntilItsTimeIsUp() {
        report(a, playing, 0)
        report(a, paused, 100)
        // Reports that change nothing do not prolong it.
        report(a, paused, 5_000)
        assertEquals(a, tracker.currentKey)
        assertEquals(100 + MediaTracker.PAUSED_LIMIT_MS, tracker.expiresAt())
        tracker.expire(99 + MediaTracker.PAUSED_LIMIT_MS)
        assertEquals(a, tracker.currentKey)
        tracker.expire(100 + MediaTracker.PAUSED_LIMIT_MS)
        assertNull(tracker.currentKey)
        assertNull(tracker.expiresAt())
        assertTrue(tracker.framesOf("a").isEmpty())
    }

    @Test
    fun silentPlayerIsGivenUp() {
        report(a, playing, 0)
        report(a, playing, 5_000)
        tracker.expire(MediaTracker.SILENCE_LIMIT_MS)
        assertEquals(a, tracker.currentKey)
        tracker.expire(5_000 + MediaTracker.SILENCE_LIMIT_MS)
        assertNull(tracker.currentKey)
    }

    @Test
    fun hiddenTabCannotStart() {
        report(a, playing, shown = false)
        assertNull(tracker.currentKey)
        report(b, playing)
        report(a, playing, shown = false)
        assertEquals(b, tracker.currentKey)
    }

    @Test
    fun playedTabGoesOnToItsNextPlayerWhileHidden() {
        report(a, playing, 0)
        report(a, paused, 1, shown = false)
        report(a, playing, 2, shown = false)
        assertTrue(tracker.current!!.report.isPlaying)
        report(aFrame, playing, 3, shown = false)
        assertEquals(aFrame, tracker.currentKey)
    }

    @Test
    fun ignoresPlayersThatNeverPlayed() {
        report(a, paused)
        report(a, gone)
        assertNull(tracker.currentKey)
        assertTrue(tracker.framesOf("a").isEmpty())
    }

    @Test
    fun droppedTabAndGoneFrameEndIt() {
        report(a, playing)
        report(aFrame, playing)
        report(aFrame, gone)
        assertEquals(a, tracker.currentKey)
        tracker.dropTab("a", 1)
        assertNull(tracker.currentKey)
        // Its last words.
        report(a, paused, 2)
        assertNull(tracker.currentKey)
    }

    @Test
    fun pageCannotFillItUpWithFrames() {
        repeat(100) { report(FrameKey("a", it), playing) }
        assertEquals(MediaTracker.MAX_FRAMES_PER_TAB, tracker.framesOf("a").size)
    }
}
