package io.github.hooh24.tobira.searchfilter

import org.json.JSONArray
import org.json.JSONObject

/**
 * uBlacklist subscription rules (#70): match patterns (scheme + host + path with `*`),
 * regular expressions (`/.../`) and exceptions (`@...`). `#` lines and anything unparseable are
 * skipped; `title/...` is out of scope. Pure Kotlin so it is unit-testable; the same regexes are
 * handed to the injected JS via [toJsJson]. Rules keep only their source: lists have thousands, and
 * just [UblacklistRules.Matcher] needs them compiled here.
 */
sealed interface UblacklistRule {

    /** Source of the regex tested against the whole URL. */
    val pattern: String

    val isException: Boolean

    data class Block(override val pattern: String) : UblacklistRule {
        override val isException: Boolean get() = false
    }

    data class Exception(override val pattern: String) : UblacklistRule {
        override val isException: Boolean get() = true
    }
}

object UblacklistRules {

    /** Parses one list line; null for comments, blanks, `title/...` and unparseable lines. */
    fun parseLine(raw: String): UblacklistRule? {

        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) return null
        val exception = line.startsWith("@")
        val body = if (exception) line.substring(1) else line
        if (body.startsWith("title/", ignoreCase = true)) return null
        val pattern = when {
            body.length >= 2 && body.startsWith("/") && body.endsWith("/") ->
                // Compiled only to skip an invalid one; what comes from a match pattern is always valid.
                body.substring(1, body.length - 1).takeIf { runCatching { Regex(it) }.isSuccess }
            else -> matchPatternToRegex(body)
        } ?: return null
        return if (exception) UblacklistRule.Exception(pattern) else UblacklistRule.Block(pattern)
    }

    fun parse(lines: Sequence<String>): List<UblacklistRule> =
        lines.mapNotNull { parseLine(it) }.toList()

    /**
     * A match pattern (scheme, host, path with `*` wildcards) becomes the source of an anchored URL regex.
     * Scheme `*` is http/https; a leading `*.` in the host covers the domain itself and its
     * subdomains; `*` elsewhere (host or path) matches anything.
     */
    fun matchPatternToRegex(pattern: String): String? {

        val schemeEnd = pattern.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = pattern.substring(0, schemeEnd).lowercase()
        val schemeRe = when (scheme) {
            "*" -> "https?"
            "http", "https" -> scheme
            else -> return null
        }
        val rest = pattern.substring(schemeEnd + 3)
        val pathStart = rest.indexOf('/')
        val host = if (pathStart < 0) rest else rest.substring(0, pathStart)
        val path = if (pathStart < 0) "" else rest.substring(pathStart)
        if (host.isEmpty()) return null
        // No inline flags: the injected JS compiles these with new RegExp, which rejects (?i:...).
        // Hosts are case-insensitive, so [normalizeForMatch] lowercases scheme+host instead.
        val hostLower = host.lowercase()
        val hostRe = if (hostLower.startsWith("*.")) {
            "([^/?#]+\\.)*" + escapeRegex(hostLower.substring(2))
        } else {
            escapeRegex(hostLower).replace("\\*", ".*")
        }
        val pathRe = when {
            // A bare domain has no path; `a.href` usually adds the slash, but accept both.
            path.isEmpty() || path == "/*" -> "(/.*)?"
            else -> escapeRegex(path).replace("\\*", ".*")
        }
        return "^$schemeRe://$hostRe(:\\d+)?$pathRe$"
    }

    private fun escapeRegex(s: String): String {

        val sb = StringBuilder(s.length + 8)
        for (c in s) {
            if ("\\^$.|?*+()[]{}".indexOf(c) >= 0) sb.append('\\')
            sb.append(c)
        }
        return sb.toString()
    }

    /** Decides whether [url] is hidden: any exception match wins, then any block match. */
    class Matcher(rules: List<UblacklistRule>) {

        private val exceptions = rules.filter { it.isException }.map { Regex(it.pattern) }
        private val blocks = rules.filterNot { it.isException }.map { Regex(it.pattern) }

        val ruleCount: Int get() = exceptions.size + blocks.size

        fun isBlocked(url: String): Boolean {

            val normalized = normalizeForMatch(url)
            if (exceptions.any { it.containsMatchIn(normalized) }) return false
            return blocks.any { it.containsMatchIn(normalized) }
        }
    }

    /** Lowercases scheme and host (case-insensitive by spec); the path keeps its case. */
    fun normalizeForMatch(url: String): String {

        val schemeEnd = url.indexOf("://")
        if (schemeEnd <= 0) return url
        var hostEnd = url.length
        for (i in schemeEnd + 3 until url.length) {
            val c = url[i]
            if (c == '/' || c == '?' || c == '#') {
                hostEnd = i
                break
            }
        }
        return url.substring(0, hostEnd).lowercase() + url.substring(hostEnd)
    }

    /**
     * Serializes the rules for the injected JS: `[{"r":"regex source","x":true}]`.
     * The JS side only runs `new RegExp(r)`, so parsing lives in exactly one place.
     */
    fun toJsJson(rules: List<UblacklistRule>): String {

        val array = JSONArray()
        for (rule in rules) {
            array.put(JSONObject().put("r", rule.pattern).put("x", rule.isException))
        }
        return array.toString()
    }
}
