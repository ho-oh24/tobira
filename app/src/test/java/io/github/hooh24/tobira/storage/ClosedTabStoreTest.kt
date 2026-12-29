package io.github.hooh24.tobira.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class ClosedTabStoreTest {

    private fun entry(url: String) = ClosedTabEntry(url = url, title = url, closedAt = 0L)

    @Test
    fun newestComesFirst() {
        val list = ClosedTabStore.add(listOf(entry("a")), entry("b"))
        assertEquals(listOf("b", "a"), list.map { it.url })
    }

    @Test
    fun sameUrlMovesToTheTop() {
        val list = ClosedTabStore.add(listOf(entry("a"), entry("b")), entry("b"))
        assertEquals(listOf("b", "a"), list.map { it.url })
    }

    @Test
    fun listIsCapped() {
        val full = (1..ClosedTabStore.MAX_ENTRIES).map { entry("u$it") }
        val list = ClosedTabStore.add(full, entry("new"))
        assertEquals(ClosedTabStore.MAX_ENTRIES, list.size)
        assertEquals("new", list.first().url)
        assertEquals("u${ClosedTabStore.MAX_ENTRIES - 1}", list.last().url)
    }
}
