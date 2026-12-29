package io.github.hooh24.tobira.media

import io.github.hooh24.tobira.media.MediaReport.State
import io.github.hooh24.tobira.model.TabState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaReportTest {

    @Test
    fun readsReports() {
        assertEquals(
            MediaReport(State.PLAYING, 12_500, 100_000, 1.5f, buffering = true),
            MediaReport.parse("""{"s":"playing","p":12.5,"d":100,"r":1.5,"w":true}"""),
        )
        // A live stream.
        assertEquals(
            MediaReport(State.PAUSED, 0, null, 1f, buffering = false),
            MediaReport.parse("""{"s":"paused","p":0,"d":null,"r":1,"w":false}"""),
        )
        assertEquals(MediaReport(State.GONE), MediaReport.parse("""{"s":"gone"}"""))
    }

    @Test
    fun positionStaysWithinTheDuration() {
        assertEquals(10_000L, MediaReport.parse("""{"s":"playing","p":99,"d":10,"r":1,"w":false}""")?.positionMs)
    }

    @Test
    fun refusesAnythingElse() {
        val bad = listOf(
            null, "", "x", "[]", "1", "{}",
            """{"s":"stop","p":1,"d":2,"r":1,"w":false}""",
            """{"s":1,"p":1,"d":2,"r":1,"w":false}""",
            """{"s":"playing","p":-1,"d":2,"r":1,"w":false}""",
            """{"s":"playing","p":"1","d":2,"r":1,"w":false}""",
            """{"s":"playing","p":1e300,"d":2,"r":1,"w":false}""",
            """{"s":"playing","d":2,"r":1,"w":false}""",
            """{"s":"playing","p":1,"d":0,"r":1,"w":false}""",
            """{"s":"playing","p":1,"d":-5,"r":1,"w":false}""",
            """{"s":"playing","p":1,"d":1e99,"r":1,"w":false}""",
            """{"s":"playing","p":1,"d":"2","r":1,"w":false}""",
            """{"s":"playing","p":1,"d":2,"r":0,"w":false}""",
            """{"s":"playing","p":1,"d":2,"r":1000,"w":false}""",
            """{"s":"playing","p":1,"d":2,"r":1,"w":"false"}""",
            """{"s":"gone","x":"${"a".repeat(MediaReport.MAX_LENGTH)}"}""",
        )
        for (text in bad) assertNull(text, MediaReport.parse(text))
    }

    @Test
    fun acceptsFramesOfWebPagesOnly() {
        val page = "https://a.test/watch?v=1#x"
        assertTrue(MediaOrigin.accepts("https://a.test", true, page))
        assertTrue(MediaOrigin.accepts("https://a.test:443", true, page))
        assertTrue(MediaOrigin.accepts("https://player.test", false, page))
        assertFalse(MediaOrigin.accepts("https://b.test", true, page))
        assertFalse(MediaOrigin.accepts("http://a.test", true, page))
        assertFalse(MediaOrigin.accepts("https://a.test:8443", true, page))
        assertFalse(MediaOrigin.accepts("https://b.test", true, "https://b.test@a.test/"))
        assertFalse(MediaOrigin.accepts("https://a.test", true, null))
        assertFalse(MediaOrigin.accepts("null", false, page))
        assertFalse(MediaOrigin.accepts("content://a.test", false, page))
    }

    @Test
    fun privateTabGivesNothingAway() {
        val tab = TabState(url = "https://secret.test/x", title = "Secret", isPrivate = true)
        assertEquals(MediaLabel("P", null), MediaLabel.of(tab, "P"))
    }

    @Test
    fun normalTabShowsTitleAndSite() {
        val tab = TabState(url = "https://a.test/x?token=1", title = "Song")
        assertEquals(MediaLabel("Song", "a.test"), MediaLabel.of(tab, "P"))
        assertEquals("a.test", MediaLabel.of(tab.copy(title = ""), "P").title)
        assertEquals(200, MediaLabel.of(tab.copy(title = "x".repeat(9_999)), "P").title.length)
    }
}
