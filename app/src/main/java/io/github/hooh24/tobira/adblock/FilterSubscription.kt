package io.github.hooh24.tobira.adblock

import io.github.hooh24.tobira.backup.ListEntry
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One subscribed ABP filter list (#7). The raw list lives in `adblock/<id>.txt`. */
data class FilterSubscription(
    val id: String,
    val url: String,
    val title: String = "",
    val enabled: Boolean = true,
    /** Last successful download (epoch ms), 0 = never. */
    val lastUpdated: Long = 0,
    /** Last download attempt, successful or not; throttles retries. */
    val lastAttempt: Long = 0,
    val failed: Boolean = false,
    val ruleCount: Int = 0,
    val expiresHours: Int = FilterLists.DEFAULT_EXPIRES_HOURS,
    /** Built-in tracker list (#36): switched by tracker blocking, not by the ad-block switch. */
    val tracker: Boolean = false,
) {
    val displayName: String get() = title.ifBlank { url }

    fun isStale(now: Long): Boolean = lastUpdated == 0L || now - lastUpdated >= expiresHours * HOUR_MS

    companion object {
        const val HOUR_MS = 3_600_000L
    }
}

object FilterLists {
    const val DEFAULT_EXPIRES_HOURS = 4 * 24
    private const val MIN_EXPIRES_HOURS = 12
    private const val MAX_EXPIRES_HOURS = 14 * 24

    val DEFAULTS: List<FilterSubscription> = listOf(
        FilterSubscription(id = "easylist", url = "https://easylist.to/easylist/easylist.txt", title = "EasyList"),
        FilterSubscription(
            id = "adguard_japanese",
            url = "https://filters.adtidy.org/extension/ublock/filters/7.txt",
            title = "AdGuard Japanese",
        ),
    )

    /** Built-in tracker lists (#36). Not shown among the ad lists and cannot be removed. */
    val TRACKERS: List<FilterSubscription> = listOf(
        FilterSubscription(
            id = "easyprivacy",
            url = "https://easylist.to/easylist/easyprivacy.txt",
            title = "EasyPrivacy",
            tracker = true,
        ),
    )

    /** Adds built-in tracker lists missing from [saved] (lists saved before #36). */
    fun withTrackers(saved: List<FilterSubscription>): List<FilterSubscription> {
        val ids = saved.mapTo(HashSet()) { it.id }
        return saved + TRACKERS.filterNot { it.id in ids }
    }

    /** What a settings backup keeps of the ad lists (#95); tracker lists are only a switch. */
    fun toBackup(subscriptions: List<FilterSubscription>): List<ListEntry> =
        subscriptions.filterNot { it.tracker }.map { ListEntry(it.url, it.title, it.enabled) }

    /**
     * The ad lists of a backup, or the current ones if [entries] is null. Lists already here keep
     * their downloaded rules. IDs name files, so they never come from the backup.
     */
    fun fromBackup(
        current: List<FilterSubscription>,
        entries: List<ListEntry>?,
        trackersEnabled: Boolean?,
    ): List<FilterSubscription> {
        val (trackers, ads) = withTrackers(current).partition { it.tracker }
        val known = (ads + DEFAULTS).distinctBy { it.url }.associateBy { it.url }
        val restored = entries?.map { entry ->
            (known[entry.url] ?: FilterSubscription(id = UUID.randomUUID().toString(), url = entry.url))
                .copy(title = entry.title, enabled = entry.enabled)
        } ?: ads
        return restored + trackers.map { it.copy(enabled = trackersEnabled ?: it.enabled) }
    }

    data class Meta(val title: String?, val expiresHours: Int?)

    /** Reads `! Title:` and `! Expires: 4 days (update frequency)` from the list header. */
    fun parseMeta(head: Sequence<String>): Meta {
        var title: String? = null
        var expires: Int? = null
        for (raw in head.take(60)) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("[")) continue
            if (!line.startsWith("!")) break
            val body = line.removePrefix("!").trim()
            val colon = body.indexOf(':')
            if (colon <= 0) continue
            val key = body.substring(0, colon).trim().lowercase()
            val value = body.substring(colon + 1).trim()
            when (key) {
                "title" -> if (title == null && value.isNotEmpty()) title = value
                "expires" -> if (expires == null) expires = parseExpires(value)
            }
        }
        return Meta(title, expires)
    }

    private val WHITESPACE_RE = Regex("\\s+")

    /** `4 days`, `12 hours`, `1 day (update frequency)` → hours, clamped; null if unreadable. */
    fun parseExpires(value: String): Int? {
        val parts = value.trim().split(WHITESPACE_RE)
        val n = parts.firstOrNull()?.toIntOrNull() ?: return null
        val unit = parts.getOrNull(1)?.lowercase().orEmpty()
        val hours = when {
            unit.startsWith("day") -> n * 24
            unit.startsWith("hour") -> n
            else -> return null
        }
        return hours.coerceIn(MIN_EXPIRES_HOURS, MAX_EXPIRES_HOURS)
    }

    /** Rejects HTML error pages and other non-list responses before they replace a good copy. */
    fun looksLikeFilterList(head: String): Boolean {
        val trimmed = head.trimStart('﻿', ' ', '\r', '\n', '\t')
        if (trimmed.startsWith("<")) return false
        return trimmed.startsWith("[Adblock", ignoreCase = true) ||
            trimmed.startsWith("!") ||
            trimmed.lineSequence().take(50).any { AbpRuleParser.parse(it) != null }
    }

    fun encode(subscriptions: List<FilterSubscription>): String {
        val array = JSONArray()
        for (s in subscriptions) {
            array.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("url", s.url)
                    put("title", s.title)
                    put("enabled", s.enabled)
                    put("lastUpdated", s.lastUpdated)
                    put("lastAttempt", s.lastAttempt)
                    put("failed", s.failed)
                    put("ruleCount", s.ruleCount)
                    put("expiresHours", s.expiresHours)
                    put("tracker", s.tracker)
                },
            )
        }
        return JSONObject().put("version", 1).put("lists", array).toString()
    }

    fun decode(json: String): List<FilterSubscription> {
        val array = JSONObject(json).optJSONArray("lists") ?: return emptyList()
        val seen = HashSet<String>()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { continue }
                val url = o.optString("url").ifBlank { continue }
                if (!seen.add(id)) continue
                add(
                    FilterSubscription(
                        id = id,
                        url = url,
                        title = o.optString("title"),
                        enabled = o.optBoolean("enabled", true),
                        lastUpdated = o.optLong("lastUpdated"),
                        lastAttempt = o.optLong("lastAttempt"),
                        failed = o.optBoolean("failed"),
                        ruleCount = o.optInt("ruleCount"),
                        expiresHours = o.optInt("expiresHours", DEFAULT_EXPIRES_HOURS),
                        tracker = o.optBoolean("tracker"),
                    ),
                )
            }
        }
    }

    /** True for an allowed (adblock-off) site: [host] equals or is a subdomain of an entry. */
    fun isHostAllowed(host: String?, allowed: Set<String>): Boolean {
        if (host == null || allowed.isEmpty()) return false
        var i = 0
        while (i >= 0) {
            if ((if (i == 0) host else host.substring(i)) in allowed) return true
            val dot = host.indexOf('.', i)
            i = if (dot < 0) -1 else dot + 1
        }
        return false
    }
}
