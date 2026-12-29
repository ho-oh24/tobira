package io.github.hooh24.tobira.bookmarks

import io.github.hooh24.tobira.backup.SettingsBackupFormat
import io.github.hooh24.tobira.model.BookmarkItem

/** The bookmarks of one folder that can be added; [path] is empty for those outside any folder. */
class BookmarkFolder(val path: List<String>, val items: List<BookmarkItem>)

/** What a bookmark file has to offer (#89). */
class BookmarkImport(
    val folders: List<BookmarkFolder>,
    /** Left out because they are registered already or come twice in the file. */
    val duplicates: Int,
    /** Left out because they are not web pages, such as `javascript:`. */
    val unsupported: Int,
) {
    companion object {
        fun of(bookmarks: List<Bookmark>, registered: Set<String>, now: Long): BookmarkImport {
            val seen = registered.toHashSet()
            val folders = LinkedHashMap<List<String>, MutableList<BookmarkItem>>()
            var duplicates = 0
            var unsupported = 0
            for (bookmark in bookmarks) {
                if (!SettingsBackupFormat.isWebUrl(bookmark.url)) {
                    unsupported++
                } else if (!seen.add(bookmark.url)) {
                    duplicates++
                } else {
                    folders.getOrPut(bookmark.folder) { mutableListOf() } +=
                        BookmarkItem(bookmark.url, bookmark.title, bookmark.addedAt?.coerceAtMost(now) ?: now)
                }
            }
            return BookmarkImport(folders.map { (path, items) -> BookmarkFolder(path, items) }, duplicates, unsupported)
        }
    }
}

/** Which of [folders]' bookmarks are chosen, and which folders show theirs. Nothing is at first. */
class BookmarkSelection(val folders: List<BookmarkFolder>) {

    sealed interface Row {
        data class Folder(val index: Int) : Row
        data class Item(val folder: Int, val item: BookmarkItem) : Row
    }

    private val chosen = folders.map { HashSet<String>() }
    // A long file starts as a list of its folders.
    private val expanded = if (folders.size == 1) mutableSetOf(0) else mutableSetOf()

    val total: Int = folders.sumOf { it.items.size }
    val count: Int get() = chosen.sumOf { it.size }

    /** In the order of the file. */
    val items: List<BookmarkItem>
        get() = folders.flatMapIndexed { index, folder -> folder.items.filter { it.url in chosen[index] } }

    fun rows(): List<Row> = buildList {
        folders.forEachIndexed { index, folder ->
            add(Row.Folder(index))
            if (index in expanded) folder.items.mapTo(this) { Row.Item(index, it) }
        }
    }

    fun countIn(folder: Int): Int = chosen[folder].size

    fun isChosen(row: Row.Item): Boolean = row.item.url in chosen[row.folder]

    fun isExpanded(folder: Int): Boolean = folder in expanded

    fun toggleExpanded(folder: Int) {
        if (!expanded.remove(folder)) expanded += folder
    }

    fun toggle(row: Row.Item) {
        val urls = chosen[row.folder]
        if (!urls.remove(row.item.url)) urls += row.item.url
    }

    /** Chooses all of a folder, or none if all were chosen. */
    fun toggleFolder(folder: Int) = choose(folder, countIn(folder) < folders[folder].items.size)

    fun toggleAll() {
        val all = count < total
        folders.indices.forEach { choose(it, all) }
    }

    private fun choose(folder: Int, all: Boolean) {
        chosen[folder].clear()
        if (all) folders[folder].items.mapTo(chosen[folder]) { it.url }
    }
}
