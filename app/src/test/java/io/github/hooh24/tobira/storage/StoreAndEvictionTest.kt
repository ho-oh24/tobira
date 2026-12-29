package io.github.hooh24.tobira.storage

import io.github.hooh24.tobira.browser.TabWebViewManager
import io.github.hooh24.tobira.model.PersistedTab
import io.github.hooh24.tobira.model.PersistedTabsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoreAndEvictionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun tabStoreRoundTripAndIndexClamp() {
        val original = PersistedTabsSnapshot(
            tabs = listOf(
                PersistedTab("t1", "https://example.com", "Example", false),
                PersistedTab("t2", "https://github.com", "GitHub", true, viewedAt = 1_700_000_000_000),
            ),
            activeIndex = 1,
        )
        val encoded = TabStore.encode(original)
        val decoded = TabStore.decode(encoded)

        assertEquals(2, decoded.tabs.size)
        assertEquals(1, decoded.activeIndex)
        assertEquals("t2", decoded.tabs[1].id)
        assertTrue(decoded.tabs[1].desktopMode)
        assertEquals(listOf(0L, 1_700_000_000_000), decoded.tabs.map { it.viewedAt })

        val outOfRange = TabStore.decode("""{"version":1,"activeIndex":99,"tabs":[{"id":"a","url":"https://a.test","title":"A","desktopMode":false}]}""")
        assertEquals(0, outOfRange.activeIndex)

        val older = TabStore.decode("""{"version":1,"activeIndex":0,"tabs":[{"id":"a","url":"https://a.test","title":"A","openedAt":7}]}""")
        assertEquals(7L, older.tabs.single().viewedAt)
    }

    @Test
    fun lruEvictionKeepsActiveAndNewestTabs() {
        val ids = (1..10).map { "t$it" }
        val timestamps = (1..10).associate { "t$it" to (it * 100L) }

        // t1 is the oldest, but it is active -> must NOT be evicted.
        // Expect t2 and t3 (next oldest 2) to be evicted so 8 remain.
        val evicted = TabWebViewManager.selectEvictionTargets(
            liveIds = ids,
            lastAccessed = timestamps,
            shownIds = listOf("t1"),
            maxLive = 8,
        )

        assertEquals(listOf("t2", "t3"), evicted)
    }

    @Test
    fun historyStoreRecordDedupeUpdateTitleAndClear() {
        val file = File(tempFolder.root, "history.json")
        val store = HistoryStore(file)

        store.record("about:blank", "Blank", 100L)
        assertEquals(0, store.getAll().size)

        store.record("https://example.com", "Example", 100L)
        store.record("https://kotlinlang.org", "Kotlin", 200L)
        store.record("https://example.com", "", 300L)

        val entries = store.getAll()
        assertEquals(2, entries.size)
        assertEquals("https://example.com", entries[0].url)
        assertEquals("Example", entries[0].title)
        assertEquals(300L, entries[0].visitedAt)

        store.updateTitle("https://example.com", "Example Updated")
        val reloaded = HistoryStore(file)
        assertEquals("Example Updated", reloaded.getAll()[0].title)

        reloaded.remove("https://kotlinlang.org")
        assertEquals(1, reloaded.getAll().size)

        reloaded.clear()
        assertEquals(0, reloaded.getAll().size)
    }
}
