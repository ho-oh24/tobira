package io.github.hooh24.tobira.storage

import android.content.Context
import io.github.hooh24.tobira.model.BookmarkItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Bookmarks (#129), each URL once. The pinned ones are the quick access items, shown in the order
 * they have here. [legacyFile] is the list from before there were bookmarks, when everything in it
 * was on the new tab page; it is taken over as pinned.
 */
class BookmarkStore(private val file: File, private val legacyFile: File? = null) {

    /** What [file] was like when [cache] last matched it; null if that is not known. */
    private var cachedStamp: FileStamp? = null

    private var cache: List<BookmarkItem> = migrate() ?: loadFromDisk()
    private var byUrl: Map<String, BookmarkItem> = cache.associateBy { it.url }

    fun getAll(): List<BookmarkItem> = cache

    /** The quick access items, in their order. */
    fun pinned(): List<BookmarkItem> = cache.filter { it.pinned }

    /** Every bookmark, the latest first. */
    fun newestFirst(): List<BookmarkItem> = cache.sortedByDescending { it.createdAt }

    /** How many more can be added. */
    val room: Int get() = (MAX_ITEMS - cache.size).coerceAtLeast(0)

    fun contains(url: String?): Boolean = find(url) != null

    fun isPinned(url: String?): Boolean = find(url)?.pinned == true

    private fun find(url: String?): BookmarkItem? = url?.let { byUrl[it] }

    /** Saves [url], or does nothing if it is saved already. */
    fun add(url: String, title: String, pinned: Boolean = false) {
        if (contains(url)) return
        save(cache + BookmarkItem(url = url, title = title.ifBlank { url }, pinned = pinned))
    }

    /** A newly pinned item goes to the end of the quick access; an unpinned one stays saved. */
    fun setPinned(url: String, pinned: Boolean) {
        val item = find(url) ?: return
        if (item.pinned == pinned) return
        save(cache - item + item.copy(pinned = pinned))
    }

    /**
     * Replaces the title/URL/icon of the item identified by [originalUrl], keeping its position and
     * createdAt. Any other item that already had [newUrl] is dropped to keep URLs unique; if that
     * one was pinned, this one is from now on.
     * Returns false if the item is missing or [newUrl] is blank.
     */
    fun update(originalUrl: String, newUrl: String, newTitle: String, newIcon: String? = null): Boolean {
        val url = newUrl.trim()
        val original = find(originalUrl)
        if (original == null || url.isEmpty()) return false
        val updated = original.copy(
            url = url,
            title = newTitle.trim(),
            icon = newIcon,
            pinned = original.pinned || isPinned(url),
        )
        save(
            cache.mapNotNull { item ->
                when (item.url) {
                    originalUrl -> updated
                    url -> null
                    else -> item
                }
            },
        )
        return true
    }

    /** Puts the items in the order of [urls] (#98); any not in it go last. */
    fun reorder(urls: List<String>) {
        val places = urls.withIndex().associate { (index, url) -> url to index }
        val sorted = cache.sortedBy { places[it.url] ?: Int.MAX_VALUE }
        if (sorted != cache) save(sorted)
    }

    fun remove(url: String) {
        if (contains(url)) save(cache.filter { it.url != url })
    }

    /** Adds [items] at the end (#89), except those whose URL is already there. Returns how many. */
    fun addAll(items: List<BookmarkItem>): Int {
        val urls = cache.mapTo(HashSet()) { it.url }
        val added = items.filter { urls.add(it.url) }
        if (added.isNotEmpty()) save(cache + added)
        return added.size
    }

    /**
     * Picks up a list restored from a backup (#95); returns whether it differs. Called on every return
     * to the browser, so an unchanged file is not read again.
     */
    fun reload(): Boolean {
        if (cachedStamp == stampOf(file)) return false
        val loaded = loadFromDisk()
        if (loaded == cache) return false
        setCache(loaded)
        return true
    }

    fun replaceAll(items: List<BookmarkItem>) = save(items)

    private fun save(items: List<BookmarkItem>) {
        writeAtomically(file, encode(items))
        cachedStamp = stampOf(file)
        setCache(items)
    }

    private fun setCache(items: List<BookmarkItem>) {
        cache = items
        byUrl = items.associateBy { it.url }
    }

    private fun loadFromDisk(): List<BookmarkItem> {
        // Taken before reading: a write in between then only means reading once more.
        val stamp = stampOf(file)
        cachedStamp = null
        val items = if (stamp.exists) {
            runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrElse { return emptyList() }
        } else {
            emptyList()
        }
        cachedStamp = stamp
        return items
    }

    /** Null when there is nothing to take over. The old file goes only once the new one is there. */
    private fun migrate(): List<BookmarkItem>? {
        val old = legacyFile?.takeIf { it.exists() && !file.exists() } ?: return null
        val items = runCatching { decode(old.readText(Charsets.UTF_8)) }.getOrNull()
            ?.distinctBy { it.url }
            ?.map { it.copy(pinned = true) }
            ?: return null
        // Should writing fail, the next start tries again.
        runCatching {
            writeAtomically(file, encode(items))
            cachedStamp = stampOf(file)
            old.delete()
        }
        return items
    }

    private data class FileStamp(val exists: Boolean, val lastModified: Long, val length: Long)

    private fun stampOf(file: File) = FileStamp(file.exists(), file.lastModified(), file.length())

    companion object {
        /** A settings backup has to be able to hold all of them. */
        const val MAX_ITEMS = 10_000

        // Not "bookmarks.json": a list from an early version had that name, and what is left of it
        // gets deleted at startup.
        private const val FILE_NAME = "local_bookmarks.json"
        private const val LEGACY_FILE_NAME = "quick_access.json"

        /** One at a time, as the first one moves the old file. */
        @Synchronized
        fun forContext(context: Context): BookmarkStore =
            BookmarkStore(File(context.filesDir, FILE_NAME), File(context.filesDir, LEGACY_FILE_NAME))

        fun encode(items: List<BookmarkItem>): String {
            val array = JSONArray()
            for (item in items) {
                array.put(
                    JSONObject().apply {
                        put("url", item.url)
                        put("title", item.title)
                        put("createdAt", item.createdAt)
                        putOpt("icon", item.icon)
                        if (item.pinned) put("pinned", true)
                    },
                )
            }
            return JSONObject().apply {
                put("version", 1)
                put("items", array)
            }.toString()
        }

        fun decode(json: String): List<BookmarkItem> {
            val root = JSONObject(json)
            val array = root.optJSONArray("items") ?: JSONArray()
            return buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val url = obj.optString("url").ifBlank { continue }
                    add(
                        BookmarkItem(
                            url = url,
                            title = obj.optString("title", url),
                            createdAt = obj.optLong("createdAt", 0L),
                            icon = obj.optString("icon").ifBlank { null },
                            pinned = obj.optBoolean("pinned", false),
                        ),
                    )
                }
            }
        }
    }
}
