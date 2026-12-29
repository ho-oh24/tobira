package io.github.hooh24.tobira.bookmarks

import io.github.hooh24.tobira.bookmarks.BookmarkSelection.Row
import io.github.hooh24.tobira.model.BookmarkItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkImportTest {

    private fun bookmark(url: String, vararg folder: String) = Bookmark(url, url, null, folder.toList())

    @Test
    fun leavesOutDuplicatesAndWhatIsNoWebPage() {
        val source = BookmarkImport.of(
            listOf(
                bookmark("https://a.test/", "x"),
                bookmark("https://known.test/", "x"),
                bookmark("https://b.test/", "y"),
                bookmark("https://a.test/", "y"),
                bookmark("javascript:alert(1)", "y"),
                bookmark("JavaScript://a.test/%0Aalert(1)"),
                bookmark("file:///sdcard/a.html"),
                bookmark("place:sort=8"),
                bookmark(""),
                bookmark("HTTP://c.test/", "x"),
            ),
            registered = setOf("https://known.test/"),
            now = 5,
        )
        assertEquals(listOf(listOf("x"), listOf("y")), source.folders.map { it.path })
        assertEquals(listOf("https://a.test/", "HTTP://c.test/"), source.folders[0].items.map { it.url })
        assertEquals(2, source.duplicates)
        assertEquals(5, source.unsupported)
        assertEquals(5L, source.folders[0].items[0].createdAt)
    }

    @Test
    fun selectsItemsFoldersAndAll() {
        val folders = listOf(
            BookmarkFolder(listOf("x"), listOf("a", "b").map { BookmarkItem(it, it, 0) }),
            BookmarkFolder(emptyList(), listOf(BookmarkItem("c", "c", 0))),
        )
        val selection = BookmarkSelection(folders)
        assertEquals(0, selection.count)
        assertEquals(listOf(Row.Folder(0), Row.Folder(1)), selection.rows())

        selection.toggleExpanded(0)
        assertEquals(4, selection.rows().size)
        val b = selection.rows()[2] as Row.Item
        selection.toggle(b)
        assertTrue(selection.isChosen(b))
        assertEquals(listOf("b"), selection.items.map { it.url })

        // From some to all, then to none.
        selection.toggleFolder(0)
        assertEquals(2, selection.countIn(0))
        selection.toggleAll()
        assertEquals(listOf("a", "b", "c"), selection.items.map { it.url })
        selection.toggleFolder(0)
        assertFalse(selection.isChosen(b))
        assertEquals(1, selection.count)
        selection.toggleAll()
        selection.toggleAll()
        assertEquals(0, selection.count)
    }
}
