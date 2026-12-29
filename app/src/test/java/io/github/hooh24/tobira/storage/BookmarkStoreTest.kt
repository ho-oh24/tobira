package io.github.hooh24.tobira.storage

import io.github.hooh24.tobira.bookmarks.BookmarkSearch
import io.github.hooh24.tobira.model.BookmarkItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BookmarkStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var file: File
    private lateinit var legacy: File

    @Before
    fun setUp() {
        file = File(tempFolder.root, "local_bookmarks.json")
        legacy = File(tempFolder.root, "quick_access.json")
    }

    private fun urls(items: List<BookmarkItem>) = items.map { it.url }

    @Test
    fun takesOverQuickAccessAsPinnedInOrder() {
        legacy.writeText(
            """{"version":1,"items":[{"url":"https://b.test","title":"B","createdAt":5,"icon":"i.png"},""" +
                """{"url":"https://a.test","title":"A","createdAt":9}]}""",
        )
        val expected = listOf(
            BookmarkItem("https://b.test", "B", 5, "i.png", pinned = true),
            BookmarkItem("https://a.test", "A", 9, pinned = true),
        )
        assertEquals(expected, BookmarkStore(file, legacy).pinned())
        assertFalse(legacy.exists())
        assertEquals(expected, BookmarkStore(file, legacy).getAll())
    }

    @Test
    fun oldQuickAccessNeverReplacesBookmarks() {
        BookmarkStore(file, legacy).add("https://a.test", "A")
        legacy.writeText("""{"version":1,"items":[{"url":"https://b.test","title":"B","createdAt":5}]}""")
        assertEquals(listOf("https://a.test"), urls(BookmarkStore(file, legacy).getAll()))
    }

    @Test
    fun keepsAnOldFileItCannotRead() {
        legacy.writeText("{")
        assertEquals(emptyList<BookmarkItem>(), BookmarkStore(file, legacy).getAll())
        assertTrue(legacy.exists())
    }

    @Test
    fun unpinningKeepsTheBookmarkAndPinningPutsItLast() {
        val store = BookmarkStore(file)
        for (name in listOf("a", "b", "c")) store.add("https://$name.test", name, pinned = name != "c")
        assertFalse(store.isPinned("https://c.test"))

        store.setPinned("https://a.test", false)
        assertTrue(store.contains("https://a.test"))
        store.setPinned("https://c.test", true)
        store.setPinned("https://a.test", true)

        assertEquals(listOf("https://b.test", "https://c.test", "https://a.test"), urls(BookmarkStore(file).pinned()))
    }

    @Test
    fun addsOnceAndRemoves() {
        val store = BookmarkStore(file)
        store.add("https://a.test", "")
        store.add("https://a.test", "again", pinned = true)
        assertEquals(listOf("https://a.test"), store.getAll().map { it.title })
        assertFalse(store.contains(null))
        assertEquals(BookmarkStore.MAX_ITEMS - 1, store.room)

        store.remove("https://a.test")
        assertEquals(emptyList<BookmarkItem>(), BookmarkStore(file).getAll())
    }

    @Test
    fun addsOnlyNewItems() {
        val store = BookmarkStore(file)
        store.add("https://a.test/", "mine", pinned = true)
        val before = store.getAll()
        val added = BookmarkItem("https://b.test/", "b", 1000)

        assertEquals(1, store.addAll(listOf(BookmarkItem("https://a.test/", "other"), added, added)))

        assertEquals(before + added, BookmarkStore(file).getAll())
    }

    @Test
    fun keepsOrderAndIcons() {
        val store = BookmarkStore(file)
        for (name in listOf("a", "x", "b", "c")) store.add("https://$name.test/", name, pinned = name != "x")
        store.update("https://b.test/", "https://b2.test/", "b", "icon.png")

        store.reorder(listOf("https://c.test/", "https://b2.test/", "https://a.test/"))

        val reloaded = BookmarkStore(file)
        assertEquals(listOf("c", "b", "a"), reloaded.pinned().map { it.title })
        assertEquals(listOf(null, "icon.png", null), reloaded.pinned().map { it.icon })
        assertEquals(4, reloaded.getAll().size)
    }

    @Test
    fun updateKeepsPositionAndPersists() {
        val store = BookmarkStore(file)
        store.add("https://a.test", "A")
        store.add("https://b.test", "B")
        store.add("https://c.test", "C", pinned = true)
        val createdAtB = store.getAll()[1].createdAt

        assertTrue(store.update("https://b.test", "  https://b2.test  ", " Bee "))
        val reloaded = BookmarkStore(file).getAll()
        assertEquals(listOf("https://a.test", "https://b2.test", "https://c.test"), urls(reloaded))
        assertEquals("Bee", reloaded[1].title)
        assertEquals(createdAtB, reloaded[1].createdAt)
        assertFalse(reloaded[1].pinned)

        // Changing to a URL that already exists drops the other entry, but not its place on the page.
        assertTrue(store.update("https://b2.test", "https://c.test", "C2"))
        assertEquals(listOf("https://a.test", "https://c.test"), urls(store.getAll()))
        assertEquals("C2", store.pinned().single().title)

        // Missing item or blank URL: no change.
        assertFalse(store.update("https://missing.test", "https://x.test", "X"))
        assertFalse(store.update("https://a.test", "   ", "A"))
        assertEquals(2, BookmarkStore(file).getAll().size)
    }

    @Test
    fun listsNewestFirstAndSearchesTitleAndUrl() {
        val store = BookmarkStore(file)
        store.addAll(
            listOf(
                BookmarkItem("https://old.test/Kotlin", "古い記事", 1),
                BookmarkItem("https://new.test/", "新しい Kotlin の記事", 3),
                BookmarkItem("https://mid.test/", "Other", 2),
            ),
        )
        val items = store.newestFirst()
        assertEquals(listOf(3L, 2L, 1L), items.map { it.createdAt })

        val search = BookmarkSearch(items)
        assertEquals(items, search.find("  "))
        assertEquals(listOf(3L, 1L), search.find("kotlin　記事").map { it.createdAt })
        assertEquals(listOf(1L), search.find("OLD.test").map { it.createdAt })
        assertEquals(emptyList<BookmarkItem>(), search.find("kotlin other"))
    }

    /** Same time and length, other content: only a reload that reads the file would notice. */
    private fun changeUnnoticed(from: String, to: String) {
        val time = file.lastModified()
        file.writeText(file.readText().replace(from, to))
        assertTrue(file.setLastModified(time))
    }

    @Test
    fun reloadSkipsAFileThatHasNotChanged() {
        BookmarkStore(file).add("https://a.test", "A")
        val loaded = BookmarkStore(file)
        changeUnnoticed("a.test", "b.test")
        assertFalse(loaded.reload())
        assertEquals(listOf("https://a.test"), urls(loaded.getAll()))

        // Its own writes count as known too.
        loaded.add("https://c.test", "C")
        changeUnnoticed("c.test", "d.test")
        assertFalse(loaded.reload())
        assertEquals(listOf("https://a.test", "https://c.test"), urls(loaded.getAll()))
    }

    @Test
    fun reloadSkipsTheFileItMigratedTo() {
        legacy.writeText("""{"version":1,"items":[{"url":"https://a.test","title":"A","createdAt":5}]}""")
        val store = BookmarkStore(file, legacy)
        changeUnnoticed("a.test", "b.test")
        assertFalse(store.reload())
        assertEquals(listOf("https://a.test"), urls(store.getAll()))
    }

    @Test
    fun reloadPicksUpWhatAnotherStoreWrote() {
        val store = BookmarkStore(file)
        assertFalse(store.reload())

        BookmarkStore(file).add("https://a.test", "A")
        assertTrue(store.reload())
        assertEquals(listOf("https://a.test"), urls(store.getAll()))
        assertFalse(store.reload())

        // Same length, later time.
        val time = file.lastModified()
        changeUnnoticed("a.test", "b.test")
        assertTrue(file.setLastModified(time + 5_000))
        assertTrue(store.reload())
        assertEquals(listOf("https://b.test"), urls(store.getAll()))

        assertTrue(file.delete())
        assertTrue(store.reload())
        assertEquals(emptyList<BookmarkItem>(), store.getAll())
    }
}
