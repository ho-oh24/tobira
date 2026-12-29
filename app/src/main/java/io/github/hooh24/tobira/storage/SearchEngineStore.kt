package io.github.hooh24.tobira.storage

import android.content.Context
import io.github.hooh24.tobira.search.SearchConfig
import io.github.hooh24.tobira.search.SearchEngine
import io.github.hooh24.tobira.search.SearchEngines
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Search engines (#5) as a small JSON file. No file yet means [SearchEngines.DEFAULT_CONFIG].
 * Reads from disk on [load] so the browser picks up edits made in the settings screen.
 */
class SearchEngineStore(private val file: File) {

    fun load(): SearchConfig {
        if (!file.exists()) return SearchEngines.DEFAULT_CONFIG
        return runCatching { decode(file.readText(Charsets.UTF_8)) }
            .getOrElse { SearchEngines.DEFAULT_CONFIG }
    }

    fun save(config: SearchConfig) {
        writeAtomically(file, encode(config))
    }

    companion object {
        private const val FILE_NAME = "search_engines.json"

        fun forContext(context: Context): SearchEngineStore =
            SearchEngineStore(File(context.filesDir, FILE_NAME))

        fun encode(config: SearchConfig): String {
            val array = JSONArray()
            for (engine in config.engines) {
                array.put(
                    JSONObject().apply {
                        put("id", engine.id)
                        put("keyword", engine.keyword)
                        put("name", engine.name)
                        put("url", engine.urlTemplate)
                        putOpt("icon", engine.icon)
                    },
                )
            }
            return JSONObject().apply {
                put("version", 1)
                config.defaultId?.let { put("defaultId", it) }
                put("engines", array)
            }.toString()
        }

        fun decode(json: String): SearchConfig {
            val root = JSONObject(json)
            val array = root.optJSONArray("engines") ?: JSONArray()
            val seenIds = HashSet<String>()
            val engines = buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { continue }
                    val keyword = obj.optString("keyword").trim()
                    val url = obj.optString("url").trim()
                    if (!SearchEngines.isValidKeyword(keyword) || url.isEmpty() || !seenIds.add(id)) continue
                    add(SearchEngine(id, keyword, obj.optString("name").trim(), url, obj.optString("icon").ifBlank { null }))
                }
            }
            val defaultId = root.optString("defaultId").ifBlank { null }
            return SearchConfig(engines, defaultId)
        }
    }
}
