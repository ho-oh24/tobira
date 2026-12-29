package io.github.hooh24.tobira.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartScrollTest {
    @Test
    fun readsWhatTheScriptSends() {
        assertEquals(PartScroll("x1.2", 120, 4000, 1800), PartScroll.parse("""{"i":"x1.2","y":120,"r":4000,"h":1800}"""))
    }

    @Test
    fun ignoresAnythingElse() {
        for (data in listOf(null, "", "[]", "{}", """{"i":"","y":1,"r":1,"h":1}""", """{"i":"a","y":"b","r":1,"h":1}""")) {
            assertNull(data, PartScroll.parse(data))
        }
        assertNull(PartScroll.parse("""{"i":"${"a".repeat(100)}","y":1,"r":1,"h":1}"""))
    }

    @Test
    fun smallPartsAreNotTheMainOne() {
        assertTrue(PartScroll("a", 0, 100, 1000).isMainPartOf(2000))
        assertFalse(PartScroll("a", 0, 100, 900).isMainPartOf(2000))
        assertFalse(PartScroll("a", 0, 100, 900).isMainPartOf(0))
    }
}
