package io.github.hooh24.tobira.bookmarks

import io.github.hooh24.tobira.model.BookmarkItem

/** Finds bookmarks whose title and URL together have every word of a query (#129). */
class BookmarkSearch(private val items: List<BookmarkItem>) {
    private val texts by lazy { items.map { "${it.title}\n${it.url}".lowercase() } }

    /** In the order given; all of them for a blank query. */
    fun find(query: String): List<BookmarkItem> {
        val words = query.lowercase().split(SPACES).filter { it.isNotEmpty() }
        if (words.isEmpty()) return items
        return items.filterIndexed { index, _ -> words.all { it in texts[index] } }
    }

    private companion object {
        /** Also the full-width one Japanese keyboards type. */
        val SPACES = Regex("[\\s\\u3000]+")
    }
}
