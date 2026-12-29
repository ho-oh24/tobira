package io.github.hooh24.tobira.search

import java.net.URLEncoder

/**
 * A search engine reachable from the address bar as `<keyword> <query>`. [urlTemplate] holds `%s`
 * where the URL-encoded query goes.
 */
data class SearchEngine(
    val id: String,
    val keyword: String,
    val name: String,
    val urlTemplate: String,
    /** Name of the logo chosen for it (#152), see HomeImages; null shows the site's icon. */
    val icon: String? = null,
) {
    val displayName: String get() = name.ifBlank { keyword }

    /** First character of [displayName], shown in place of a missing icon (#104). */
    val initial: String
        get() = displayName.trim().let { it.take(if (it.length >= 2 && it[0].isHighSurrogate()) 2 else 1) }

    fun buildUrl(query: String): String = SearchEngines.fillTemplate(urlTemplate, query)
}

/** Engines plus which one plain (non-URL, non-shortcut) input uses. */
data class SearchConfig(
    val engines: List<SearchEngine>,
    val defaultId: String?,
) {
    /** The engine plain input searches with; null if the list is empty. */
    val defaultEngine: SearchEngine?
        get() = engines.firstOrNull { it.id == defaultId } ?: engines.firstOrNull()

    val defaultTemplate: String
        get() = defaultEngine?.urlTemplate ?: SearchEngines.FALLBACK_TEMPLATE
}

/** `<keyword><space><query>` resolved against the engine list. */
data class ShortcutMatch(
    val engine: SearchEngine,
    val query: String,
) {
    val url: String get() = engine.buildUrl(query)
}

object SearchEngines {
    const val PLACEHOLDER = "%s"
    const val FALLBACK_TEMPLATE = "https://www.google.com/search?q=%s"

    val DEFAULTS: List<SearchEngine> = listOf(
        SearchEngine("google", "g", "Google", "https://www.google.com/search?q=%s"),
        SearchEngine("x", "x", "X", "https://x.com/search?q=%s"),
        SearchEngine("youtube", "y", "YouTube", "https://www.youtube.com/results?search_query=%s"),
        SearchEngine("wikipedia_ja", "w", "Wikipedia", "https://ja.wikipedia.org/w/index.php?search=%s"),
        SearchEngine("amazon_jp", "a", "Amazon", "https://www.amazon.co.jp/s?k=%s"),
    )

    val DEFAULT_CONFIG = SearchConfig(DEFAULTS, DEFAULTS.first().id)

    /** Half-width space or the full-width space (U+3000) some Japanese IMEs insert. */
    private fun isSeparator(c: Char): Boolean = c == ' ' || c == '　'

    /**
     * Matches input of the form `<keyword><space><query>` (keyword case-insensitive, leading
     * whitespace ignored). Returns null when no engine matches or the query is blank.
     */
    fun matchShortcut(input: String, engines: List<SearchEngine>): ShortcutMatch? {
        val text = input.trimStart(' ', '　')
        val sep = text.indexOfFirst { isSeparator(it) }
        if (sep <= 0) return null
        val keyword = text.substring(0, sep)
        val query = text.substring(sep + 1).trim(' ', '　')
        if (query.isEmpty()) return null
        val engine = engines.firstOrNull { it.keyword.equals(keyword, ignoreCase = true) } ?: return null
        return ShortcutMatch(engine, query)
    }

    /**
     * The engine search [input] asks for: a keyword in it wins over [picked], the engine chosen for
     * this edit (#104). Null leaves it to the URL / default engine rules.
     */
    fun matchEngine(input: String, engines: List<SearchEngine>, picked: SearchEngine?): ShortcutMatch? {
        matchShortcut(input, engines)?.let { return it }
        val query = input.trim()
        return if (picked == null || query.isEmpty()) null else ShortcutMatch(picked, query)
    }

    private val WEB_HOST_REGEX = Regex("^https?://(?:[^/?#@]*@)?([a-z0-9.-]+)(?::\\d*)?(?:[/?#]|$)")
    private val SITE_VARIANT_LABELS = setOf("www", "m", "mobile")

    /**
     * Host naming the site of a page URL or a search template, for its icon (#104). The mobile and
     * desktop hosts of a site count as one: searching www.youtube.com ends up on m.youtube.com.
     */
    fun siteKey(url: String): String? {
        val host = WEB_HOST_REGEX.find(url.trim().lowercase())?.groupValues?.get(1) ?: return null
        val labels = host.split('.').filter { it.isNotEmpty() }
        // The last two labels are the site's own name, whatever they are.
        return labels.filterIndexed { i, label -> i >= labels.size - 2 || label !in SITE_VARIANT_LABELS }
            .joinToString(".")
            .ifEmpty { null }
    }

    /** Replaces every `%s` in [template] with the encoded query; appends it if there is none. */
    fun fillTemplate(template: String, query: String): String {
        // URLEncoder emits '+' for spaces, which is only valid in query strings; %20 works anywhere.
        val encoded = URLEncoder.encode(query, Charsets.UTF_8.name()).replace("+", "%20")
        return if (template.contains(PLACEHOLDER)) {
            template.replace(PLACEHOLDER, encoded)
        } else {
            template + encoded
        }
    }

    fun isValidKeyword(keyword: String): Boolean =
        keyword.isNotEmpty() && keyword.none { it.isWhitespace() }

    fun isValidTemplate(template: String): Boolean {
        val t = template.trim()
        return t.contains(PLACEHOLDER) &&
            (t.startsWith("https://", ignoreCase = true) || t.startsWith("http://", ignoreCase = true))
    }
}
