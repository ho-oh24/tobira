package io.github.hooh24.tobira.storage

import io.github.hooh24.tobira.model.PageTitle
import io.github.hooh24.tobira.model.PersistedTab
import io.github.hooh24.tobira.model.PersistedTabsSnapshot
import io.github.hooh24.tobira.model.TabState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class TabStore(private val file: File) {

    fun load(): PersistedTabsSnapshot {
        if (!file.exists()) return PersistedTabsSnapshot(emptyList(), 0)
        return runCatching { decode(file.readText(Charsets.UTF_8)) }
            .getOrElse { PersistedTabsSnapshot(emptyList(), 0) }
    }

    fun save(tabs: List<TabState>, activeIndex: Int) {
        writeAtomically(file, encode(snapshotOf(tabs, activeIndex)))
    }

    companion object {
        /** Leaves out private tabs (#88); with one of those active, its neighbour is instead. */
        fun snapshotOf(tabs: List<TabState>, activeIndex: Int): PersistedTabsSnapshot {
            val saved = tabs.filterNot { it.isPrivate }
            val savedBefore = tabs.take(activeIndex.coerceAtLeast(0)).count { !it.isPrivate }
            return PersistedTabsSnapshot(
                tabs = saved.map {
                    PersistedTab(
                        id = it.id,
                        url = it.url,
                        title = it.title,
                        desktopMode = it.desktopMode,
                        viewedAt = it.viewedAt,
                    )
                },
                activeIndex = savedBefore.coerceIn(0, (saved.size - 1).coerceAtLeast(0)),
            )
        }

        fun encode(snapshot: PersistedTabsSnapshot): String {
            val array = JSONArray()
            for (tab in snapshot.tabs) {
                array.put(
                    JSONObject().apply {
                        put("id", tab.id)
                        put("url", tab.url)
                        put("title", tab.title)
                        put("desktopMode", tab.desktopMode)
                        put("viewedAt", tab.viewedAt)
                    },
                )
            }
            return JSONObject().apply {
                put("version", 1)
                put("activeIndex", snapshot.activeIndex)
                put("tabs", array)
            }.toString()
        }

        fun decode(json: String): PersistedTabsSnapshot {
            val root = JSONObject(json)
            val array = root.optJSONArray("tabs") ?: JSONArray()
            val tabs = buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { continue }
                    add(
                        PersistedTab(
                            id = id,
                            url = obj.optString("url", ""),
                            title = PageTitle.clean(obj.optString("title", "")),
                            desktopMode = obj.optBoolean("desktopMode", false),
                            // Until #119 was changed, when it was opened was kept instead.
                            viewedAt = obj.optLong("viewedAt", obj.optLong("openedAt", 0)),
                        ),
                    )
                }
            }
            val rawIndex = root.optInt("activeIndex", 0)
            val clampedIndex = if (tabs.isEmpty()) 0 else rawIndex.coerceIn(0, tabs.lastIndex)
            return PersistedTabsSnapshot(tabs, clampedIndex)
        }
    }
}

internal fun writeAtomically(target: File, content: String) {
    writeAtomically(target, content.toByteArray(Charsets.UTF_8))
}

internal fun writeAtomically(target: File, content: ByteArray) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, "${target.name}.tmp")
    tmp.writeBytes(content)
    if (!tmp.renameTo(target)) {
        target.writeBytes(content)
        tmp.delete()
    }
}
