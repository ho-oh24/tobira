package io.github.hooh24.tobira.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoTapScriptTest {
    @Test
    fun readsWhatTheScriptSends() {
        assertEquals(10, VideoTapScript.parse("10"))
        assertEquals(-30, VideoTapScript.parse("-30"))
    }

    @Test
    fun ignoresWhatAPageMakesUp() {
        for (data in listOf(null, "", "0", "7", "1e3", "999999999999", "36010", "<b>10</b>")) {
            assertNull(data, VideoTapScript.parse(data))
        }
    }
}
