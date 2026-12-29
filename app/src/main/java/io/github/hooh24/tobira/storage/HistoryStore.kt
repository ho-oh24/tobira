package io.github.hooh24.tobira.storage

import io.github.hooh24.tobira.model.HistoryEntry
import io.github.hooh24.tobira.model.PageTitle
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Visited pages. Web pages are kept, and so are HTML files opened from other apps (#50, #56):
 * those are served from [localHtmlPrefix] (tobira's own FileProvider) and stay loadable until the
 * copy is pruned.
 */
class HistoryStore(
    private val file: File,
    private val localHtmlPrefix: String? = null,
) {

    private var cache: MutableList<HistoryEntry> = loadFromDisk().toMutableList()

    fun getAll(): List<HistoryEntry> = cache.toList()

    fun record(url: String, title: String, visitedAt: Long = System.currentTimeMillis()) {
        val trimmedUrl = url.trim()
        if (!isRecordable(trimmedUrl, localHtmlPrefix)) return

        val existingIndex = cache.indexOfFirst { it.url == trimmedUrl }
        val previousTitle = if (existingIndex >= 0) cache[existingIndex].title else ""
        if (existingIndex >= 0) {
            cache.removeAt(existingIndex)
        }

        val resolvedTitle = title.trim().ifBlank { previousTitle.ifBlank { fallbackTitle(trimmedUrl) } }
        cache.add(0, HistoryEntry(url = trimmedUrl, title = resolvedTitle, visitedAt = visitedAt))
        while (cache.size > MAX_ENTRIES) {
            cache.removeAt(cache.lastIndex)
        }
        persist()
    }

    fun updateTitle(url: String, title: String) {
        val trimmedUrl = url.trim()
        val trimmedTitle = title.trim()
        if (trimmedUrl.isBlank() || trimmedTitle.isBlank()) return
        val index = cache.indexOfFirst { it.url == trimmedUrl }
        if (index < 0) return
        val existing = cache[index]
        if (existing.title == trimmedTitle) return
        cache[index] = existing.copy(title = trimmedTitle)
        persist()
    }

    fun remove(url: String) {
        if (cache.removeAll { it.url == url }) {
            persist()
        }
    }

    fun clear() {
        if (cache.isNotEmpty()) {
            cache.clear()
            persist()
        }
    }

    private fun loadFromDisk(): List<HistoryEntry> {
        if (!file.exists()) return emptyList()
        return runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrElse { emptyList() }
    }

    private fun persist() {
        writeAtomically(file, encode(cache))
    }

    companion object {
        const val MAX_ENTRIES = 500

        /** Web pages, and local HTML files under [localHtmlPrefix]. */
        fun isRecordable(url: String, localHtmlPrefix: String?): Boolean {
            if (url.isBlank()) return false
            val lower = url.lowercase()
            if (lower.startsWith("http://") || lower.startsWith("https://")) return true
            return localHtmlPrefix != null && url.startsWith(localHtmlPrefix)
        }

        /** The URL, or for a local file its file name, which reads better than a content:// URL. */
        fun fallbackTitle(url: String): String {
            if (!url.startsWith("content://")) return url
            val name = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
            return runCatching { java.net.URLDecoder.decode(name, "UTF-8") }.getOrDefault(name).ifBlank { url }
        }

        fun encode(entries: List<HistoryEntry>): String {
            val array = JSONArray()
            for (entry in entries) {
                array.put(
                    JSONObject().apply {
                        put("url", entry.url)
                        put("title", entry.title)
                        put("visitedAt", entry.visitedAt)
                    },
                )
            }
            return JSONObject().apply {
                put("version", 1)
                put("entries", array)
            }.toString()
        }

        fun decode(json: String): List<HistoryEntry> {
            val root = JSONObject(json)
            val array = root.optJSONArray("entries") ?: JSONArray()
            return buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val url = obj.optString("url").ifBlank { continue }
                    add(
                        HistoryEntry(
                            url = url,
                            title = PageTitle.clean(obj.optString("title")).ifEmpty { fallbackTitle(url) },
                            visitedAt = obj.optLong("visitedAt", 0L),
                        ),
                    )
                }
            }
        }
    }
}
