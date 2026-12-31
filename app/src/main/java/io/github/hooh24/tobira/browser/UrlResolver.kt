package io.github.hooh24.tobira.browser

import io.github.hooh24.tobira.search.SearchConfig
import io.github.hooh24.tobira.search.SearchEngine
import io.github.hooh24.tobira.search.SearchEngines

object UrlResolver {
    /** Used when no search engine is configured (see [SearchConfig.defaultTemplate]). */
    const val SEARCH_URL_TEMPLATE = SearchEngines.FALLBACK_TEMPLATE

    private val SCHEME_WITH_AUTHORITY = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.+")
    private val KNOWN_OPAQUE_SCHEMES = setOf("about:", "javascript:", "data:", "file:", "view-source:", "blob:")
    private val HTTP_USER_INFO_PREFIX = Regex("^(https?://)[^/?#\\s]*@", RegexOption.IGNORE_CASE)
    private val LOCALHOST_REGEX = Regex("^localhost(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE)
    private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(:\\d+)?(/.*)?$")
    private val IPV6_REGEX = Regex("^\\[[0-9a-fA-F:]+](:\\d+)?(/.*)?$")
    /** Ends at Japanese brackets and punctuation too; other non-ASCII characters can be in a path. */
    private val WEB_URL_IN_TEXT = Regex("https?://[^\\s\u3000<>\"「」『』【】（）、。]+", RegexOption.IGNORE_CASE)
    private const val TRAILING_PUNCTUATION = ".,;:!?'"
    private val DOMAIN_HOST_REGEX = Regex("^(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\\.)+(?:[a-zA-Z]{2,63}|xn--[a-zA-Z0-9-]{2,59})$")

    /**
     * Address bar input: `<keyword> <query>` engine shortcuts first, then the URL / search rules of
     * [resolveInput] with the configured default engine.
     *
     * With an engine [picked] for this edit (#104) everything is a query for it, even what looks
     * like a URL, except [uneditedText]: what the bar held when editing began.
     */
    fun resolveAddressInput(
        rawInput: String,
        config: SearchConfig,
        picked: SearchEngine? = null,
        uneditedText: String? = null,
    ): String? {
        SearchEngines.matchEngine(rawInput, config.engines, picked.takeIf { rawInput != uneditedText })
            ?.let { return it.url }
        return resolveInput(rawInput, config.defaultTemplate)
    }

    fun resolveInput(rawInput: String, searchTemplate: String = SEARCH_URL_TEMPLATE): String? {
        val input = rawInput.trim()
        if (input.isEmpty()) return null

        val hasWhitespace = input.any { it.isWhitespace() }
        if (hasWhitespace) {
            return buildSearchUrl(input, searchTemplate)
        }

        val lower = input.lowercase()
        if (SCHEME_WITH_AUTHORITY.matches(input) || KNOWN_OPAQUE_SCHEMES.any { lower.startsWith(it) }) {
            return input
        }

        if (LOCALHOST_REGEX.matches(input) || IPV4_REGEX.matches(input) || IPV6_REGEX.matches(input)) {
            return "http://$input"
        }

        val hostCandidate = extractHostBeforePortOrPath(input)
        if (hostCandidate != null && DOMAIN_HOST_REGEX.matches(hostCandidate)) {
            return "https://$input"
        }

        return buildSearchUrl(input, searchTemplate)
    }

    /**
     * Query from another app (`ACTION_WEB_SEARCH` / `ACTION_SEARCH`): opens `http(s)` URLs and bare
     * domains, while treating any non-web scheme (`javascript:`, `data:`, `file:`, `content:` …)
     * as a plain search query so external callers cannot inject script or local URIs.
     */
    fun resolveExternalSearchInput(rawInput: String, searchTemplate: String = SEARCH_URL_TEMPLATE): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val resolved = resolveInput(trimmed, searchTemplate) ?: return null
        return if (resolved.startsWith("http://", ignoreCase = true) ||
            resolved.startsWith("https://", ignoreCase = true)
        ) {
            resolved
        } else {
            buildSearchUrl(trimmed, searchTemplate)
        }
    }

    /**
     * Text shared from another app (`ACTION_SEND`, #178): opens the first `http(s)` URL in it, as
     * shopping apps etc. put the product name around the link. Without one, the text is handled
     * like a query from another app.
     */
    fun resolveSharedText(text: String, searchTemplate: String = SEARCH_URL_TEMPLATE): String? =
        WEB_URL_IN_TEXT.find(text)?.value?.let(::trimAfterUrl)
            ?: resolveExternalSearchInput(text, searchTemplate)

    /** Drops punctuation of the sentence around [url]; a `)` stays if it is opened in the URL. */
    private fun trimAfterUrl(url: String): String {
        var end = url.length
        while (end > 0) {
            val last = url[end - 1]
            val unopened = last == ')' &&
                url.substring(0, end).let { part -> part.count { it == ')' } > part.count { it == '(' } }
            if (last !in TRAILING_PUNCTUATION && !unopened) break
            end--
        }
        return url.substring(0, end)
    }

    fun buildSearchUrl(query: String, searchTemplate: String = SEARCH_URL_TEMPLATE): String =
        SearchEngines.fillTemplate(searchTemplate, query)

    /** Whether two tab URLs show the same page (#61): the fragment and a trailing slash do not count. */
    fun isSamePage(a: String, b: String): Boolean {
        fun key(url: String) = url.trim().substringBefore('#').trimEnd('/')
        if (a.isBlank() || b.isBlank()) return false
        return key(a) == key(b)
    }

    fun formatForAddressBar(url: String?): String {
        if (url.isNullOrBlank() || url == "about:blank") return ""
        val withoutUser = HTTP_USER_INFO_PREFIX.replace(url, "$1")
        return withoutUser.replace(Regex("^https://", RegexOption.IGNORE_CASE), "").trimEnd('/')
    }

    fun extractHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return runCatching {
            java.net.URI(url).host.orEmpty()
        }.getOrDefault("")
    }

    private fun extractHostBeforePortOrPath(input: String): String? {
        val pathSplit = input.indexOfAny(charArrayOf('/', '?', '#'))
        val authority = if (pathSplit >= 0) input.substring(0, pathSplit) else input
        if (authority.isEmpty() || authority.contains('@')) return null
        val colonIdx = authority.indexOf(':')
        if (colonIdx >= 0) {
            val portPart = authority.substring(colonIdx + 1)
            if (portPart.isEmpty() || !portPart.all { it.isDigit() }) return null
            return authority.substring(0, colonIdx)
        }
        return authority
    }
}
