package io.github.hooh24.tobira.storage

import io.github.hooh24.tobira.model.PageTitle
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A tab that was closed, for the "最近閉じたタブ" list (#55). */
data class ClosedTabEntry(
    val url: String,
    val title: String,
    val closedAt: Long = System.currentTimeMillis(),
)

/** Recently closed tabs, newest first, kept across restarts (#55). */
class ClosedTabStore(private val file: File) {

    private var cache: MutableList<ClosedTabEntry> = loadFromDisk().toMutableList()

    fun getAll(): List<ClosedTabEntry> = cache.toList()

    fun record(url: String, title: String) {
        if (url.isBlank()) return
        cache = add(cache, ClosedTabEntry(url = url, title = title)).toMutableList()
        persist()
    }

    /** Drops the newest entry for [url]: the tab was reopened. */
    fun remove(url: String) {
        val index = cache.indexOfFirst { it.url == url }
        if (index < 0) return
        cache.removeAt(index)
        persist()
    }

    fun clear() {
        if (cache.isEmpty()) return
        cache.clear()
        persist()
    }

    private fun loadFromDisk(): List<ClosedTabEntry> {
        if (!file.exists()) return emptyList()
        return runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrElse { emptyList() }
    }

    private fun persist() {
        writeAtomically(file, encode(cache))
    }

    companion object {
        const val MAX_ENTRIES = 25

        /** [entry] first; an older entry with the same URL goes away, and the list is capped. */
        fun add(entries: List<ClosedTabEntry>, entry: ClosedTabEntry): List<ClosedTabEntry> =
            (listOf(entry) + entries.filter { it.url != entry.url }).take(MAX_ENTRIES)

        fun encode(entries: List<ClosedTabEntry>): String {
            val array = JSONArray()
            for (entry in entries) {
                array.put(
                    JSONObject().apply {
                        put("url", entry.url)
                        put("title", entry.title)
                        put("closedAt", entry.closedAt)
                    },
                )
            }
            return JSONObject().apply {
                put("version", 1)
                put("entries", array)
            }.toString()
        }

        fun decode(json: String): List<ClosedTabEntry> {
            val array = JSONObject(json).optJSONArray("entries") ?: JSONArray()
            return buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val url = obj.optString("url").ifBlank { continue }
                    add(ClosedTabEntry(url, PageTitle.clean(obj.optString("title")), obj.optLong("closedAt", 0L)))
                }
            }
        }
    }
}
