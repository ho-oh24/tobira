package io.github.hooh24.tobira.adblock

/**
 * Adblock Plus filter engine (#7). Pure Kotlin so it can be unit tested on the JVM.
 *
 * Supported: `||host^` / `|` anchors, `*`, `^`, `@@` exceptions, `$third-party` (and `~`),
 * `domain=`, resource types, `$match-case`, `$document`, and element hiding (#91): `##`,
 * `#@#`, `@@…$elemhide` / `$generichide`. Extended cosmetic rules, regex rules and
 * rules with options we don't implement (`$csp`, `$redirect`, `$removeparam`, `$popup`, …) are
 * skipped so they never block something they shouldn't.
 *
 * Lookup: rules are bucketed by their `||host` (looked up by request host suffixes) or by one
 * literal token that must appear as a whole token in the URL, so a request only checks the
 * handful of rules that could possibly match. Immutable once built: safe to share across the
 * WebView IO threads.
 */
class AbpFilterEngine private constructor(
    private val blocking: RuleIndex,
    private val exceptions: RuleIndex,
    private val cosmetic: CosmeticIndex,
    /** Network rules only. */
    val ruleCount: Int,
    /** Element-hiding rules and the exceptions that only concern them. */
    val cosmeticRuleCount: Int,
) {

    /** True when [url] (requested from a page at [pageUrl]) should be blocked. */
    fun shouldBlock(url: String, pageUrl: String?, typeMask: Int, pageHost: String? = null): Boolean =
        findBlockingRule(url, pageUrl, typeMask, pageHost) != null

    /** The rule blocking the request, or null when it is allowed. */
    fun findBlockingRule(
        url: String,
        pageUrl: String?,
        typeMask: Int,
        pageHost: String? = null,
    ): NetworkRule? {
        val request = Request.of(url, pageUrl, typeMask, pageHost) ?: return null
        val rule = blocking.find(request) ?: return null
        if (exceptions.find(request) != null) return null
        if (typeMask != ResourceType.DOCUMENT && pageUrl != null) {
            // `@@||site^$document` turns blocking off for the whole page.
            val page = Request.ofPage(pageUrl, ResourceType.DOCUMENT)
            if (page != null && exceptions.find(page) != null) return null
        }
        return rule
    }

    /**
     * The stylesheet hiding ad slots on the page at [pageUrl], or null when there is nothing to
     * hide, the page isn't http(s), or a `$document` / `$elemhide` exception covers it.
     */
    fun cosmeticCss(pageUrl: String?): CosmeticCss? {
        if (pageUrl == null || cosmetic.isEmpty) return null
        if (!pageUrl.startsWith("http://", ignoreCase = true) && !pageUrl.startsWith("https://", ignoreCase = true)) return null
        val page = Request.ofPage(pageUrl, ResourceType.DOCUMENT or ResourceType.ELEMHIDE) ?: return null
        if (exceptions.find(page) != null) return null
        val includeGeneric = exceptions.find(page.withTypeMask(ResourceType.GENERICHIDE)) == null
        return cosmetic.css(page.host, includeGeneric).takeUnless { it.isEmpty }
    }

    class Builder {
        private val blocking = RuleIndex.Builder()
        private val exceptions = RuleIndex.Builder()
        private val cosmetic = CosmeticIndex.Builder()
        private var networkCount = 0
        private var cosmeticCount = 0

        /**
         * Adds every supported rule in [lines], leaving out element hiding unless
         * [includeCosmetic]; returns how many were added.
         */
        fun addLines(lines: Sequence<String>, includeCosmetic: Boolean = true): Int {
            val before = networkCount + cosmeticCount
            for (line in lines) {
                val rule = AbpRuleParser.parse(line)
                if (rule != null) {
                    val hidingOnly = rule.typeMask and ResourceType.HIDING.inv() == 0
                    if (hidingOnly && !includeCosmetic) continue
                    if (rule.isException) exceptions.add(rule) else blocking.add(rule)
                    if (hidingOnly) cosmeticCount++ else networkCount++
                } else if (includeCosmetic) {
                    cosmetic.add(CosmeticRuleParser.parse(line) ?: continue)
                    cosmeticCount++
                }
            }
            return networkCount + cosmeticCount - before
        }

        fun addText(text: String): Int = addLines(text.lineSequence())

        fun build(): AbpFilterEngine =
            AbpFilterEngine(blocking.build(), exceptions.build(), cosmetic.build(), networkCount, cosmeticCount)
    }

    companion object {
        fun parse(text: String): AbpFilterEngine = Builder().apply { addText(text) }.build()
    }
}

/** Resource type bits. A rule matches when its mask and the request's mask intersect. */
object ResourceType {
    const val SCRIPT = 1
    const val IMAGE = 1 shl 1
    const val STYLESHEET = 1 shl 2
    const val XMLHTTPREQUEST = 1 shl 3
    const val SUBDOCUMENT = 1 shl 4
    const val MEDIA = 1 shl 5
    const val FONT = 1 shl 6
    const val OTHER = 1 shl 7
    const val OBJECT = 1 shl 8
    const val PING = 1 shl 9
    const val WEBSOCKET = 1 shl 10
    const val DOCUMENT = 1 shl 11

    /** Exceptions turning off all element hiding, or only the rules for every site, on a page. */
    const val ELEMHIDE = 1 shl 12
    const val GENERICHIDE = 1 shl 13
    const val HIDING = ELEMHIDE or GENERICHIDE

    /** Rules without type options: everything except the page itself. */
    const val DEFAULT = DOCUMENT - 1

    /** What a request we can't classify might be (fetch with `Accept: *` and no extension). */
    const val UNKNOWN = SCRIPT or XMLHTTPREQUEST or OTHER

    private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "gif", "webp", "avif", "svg", "ico", "bmp")
    private val FONT_EXT = setOf("woff", "woff2", "ttf", "otf", "eot")
    private val MEDIA_EXT = setOf("mp4", "webm", "mp3", "m4a", "m4s", "m3u8", "ogg", "oga", "wav", "flac", "aac", "ts")

    fun fromFetchDest(fetchDest: String?): Int? = when (fetchDest?.lowercase()) {
        "script", "worker", "sharedworker", "serviceworker" -> SCRIPT
        "image" -> IMAGE
        "style" -> STYLESHEET
        "iframe", "frame", "document" -> SUBDOCUMENT
        "audio", "video", "track" -> MEDIA
        "font" -> FONT
        "object", "embed" -> OBJECT
        else -> null
    }

    /**
     * Best-effort type for a subresource from what WebView exposes: `Sec-Fetch-Dest` when present,
     * then the `Accept` header, then the path extension.
     */
    fun infer(url: String, accept: String?, fetchDest: String?): Int {
        if (url.startsWith("ws:", ignoreCase = true) || url.startsWith("wss:", ignoreCase = true)) return WEBSOCKET
        fromFetchDest(fetchDest)?.let { return it }
        val acceptLower = accept?.lowercase().orEmpty()
        when {
            acceptLower.startsWith("text/css") -> return STYLESHEET
            acceptLower.startsWith("image/") -> return IMAGE
            acceptLower.startsWith("text/html") -> return SUBDOCUMENT
            acceptLower.startsWith("video/") || acceptLower.startsWith("audio/") -> return MEDIA
        }
        when (extensionOf(url).orEmpty()) {
            "js", "mjs" -> return SCRIPT
            "css" -> return STYLESHEET
            in IMAGE_EXT -> return IMAGE
            in FONT_EXT -> return FONT
            in MEDIA_EXT -> return MEDIA
            "json", "xml" -> return XMLHTTPREQUEST
            "html", "htm" -> return SUBDOCUMENT
        }
        if (acceptLower.startsWith("application/json")) return XMLHTTPREQUEST
        return UNKNOWN
    }

    private fun extensionOf(url: String): String? {
        val hostStart = url.indexOf("://").let { if (it < 0) 0 else it + 3 }
        var end = url.length
        for (i in hostStart until url.length) {
            val c = url[i]
            if (c == '?' || c == '#') {
                end = i
                break
            }
        }
        val slash = url.lastIndexOf('/', end - 1)
        if (slash < hostStart) return null
        val dot = url.lastIndexOf('.', end - 1)
        if (dot <= slash || end - dot - 1 !in 1..5) return null
        return url.substring(dot + 1, end).lowercase()
    }
}

/** One parsed network rule. [pattern] has anchors stripped and is lowercased unless [matchCase]. */
class NetworkRule(
    val pattern: String,
    val hostAnchor: Boolean,
    val startAnchor: Boolean,
    val endAnchor: Boolean,
    val matchCase: Boolean,
    val isException: Boolean,
    val typeMask: Int,
    /** 1 = third-party only, -1 = first-party only, 0 = either. */
    val thirdParty: Int,
    val includeDomains: Array<String>?,
    val excludeDomains: Array<String>?,
) {
    internal fun matches(request: Request): Boolean {
        if (typeMask and request.typeMask == 0) return false
        if (thirdParty != 0 && (thirdParty == 1) != request.thirdParty) return false
        if ((includeDomains != null || excludeDomains != null) &&
            !DomainScope.matches(request.pageHost, includeDomains, excludeDomains)
        ) {
            return false
        }
        return urlMatches(if (matchCase) request.url else request.lowerUrl, request.hostStart, request.hostEnd)
    }

    private fun urlMatches(url: String, hostStart: Int, hostEnd: Int): Boolean {
        if (hostAnchor) {
            for (p in hostStart until hostEnd) {
                if ((p == hostStart || url[p - 1] == '.') && Glob.matches(pattern, url, p, endAnchor, true)) {
                    return true
                }
            }
            return false
        }
        return Glob.matches(pattern, url, 0, endAnchor, startAnchor)
    }

    override fun toString(): String = buildString {
        if (isException) append("@@")
        if (hostAnchor) append("||") else if (startAnchor) append('|')
        append(pattern)
        if (endAnchor) append('|')
    }
}

/** A rule's `domain=` / `a.com,~b.a.com##` list: the most specific entry covering the page wins. */
internal object DomainScope {

    fun matches(pageHost: String?, includeDomains: Array<String>?, excludeDomains: Array<String>?): Boolean {
        if (pageHost == null) return includeDomains == null
        val include = longestMatch(includeDomains, pageHost)
        val exclude = longestMatch(excludeDomains, pageHost)
        if (exclude > include) return false
        return include > 0 || includeDomains == null
    }

    private fun longestMatch(domains: Array<String>?, host: String): Int {
        if (domains == null) return 0
        var best = 0
        for (d in domains) {
            if (d.length > best && UrlParts.isSameOrSubdomain(host, d)) best = d.length
        }
        return best
    }
}

/** ABP wildcard matching without regex: `*` = anything, `^` = separator or end of URL. */
internal object Glob {

    fun matches(pattern: String, s: String, start: Int, endAnchor: Boolean, anchored: Boolean): Boolean {
        var p = 0
        var u = start
        var hasStar = !anchored
        var starP = 0
        var starU = start
        val pl = pattern.length
        val sl = s.length
        while (true) {
            if (p < pl) {
                val c = pattern[p]
                if (c == '*') {
                    hasStar = true
                    starP = p + 1
                    starU = u
                    p++
                    continue
                }
                if (u < sl) {
                    val ch = s[u]
                    if (if (c == '^') isSeparator(ch) else c == ch) {
                        p++
                        u++
                        continue
                    }
                } else if (c == '^') {
                    p++
                    continue
                }
            } else if (!endAnchor || u == sl) {
                return true
            }
            if (!hasStar || starU >= sl) return false
            starU++
            u = starU
            p = starP
        }
    }

    fun isSeparator(c: Char): Boolean =
        !(c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '-' || c == '.' || c == '%' || c.code >= 0x80)
}

/** A request prepared once for matching against many rules. */
internal class Request(
    val url: String,
    val lowerUrl: String,
    val hostStart: Int,
    val hostEnd: Int,
    val pageHost: String?,
    val typeMask: Int,
) {
    val host: String = lowerUrl.substring(hostStart, hostEnd)

    val thirdParty: Boolean by lazy(LazyThreadSafetyMode.NONE) {
        pageHost != null && UrlParts.registrableDomain(host) != UrlParts.registrableDomain(pageHost)
    }

    fun withTypeMask(newTypeMask: Int): Request =
        Request(url, lowerUrl, hostStart, hostEnd, pageHost, newTypeMask)

    companion object {
        fun of(url: String, pageUrl: String?, typeMask: Int, precomputedPageHost: String? = null): Request? {
            val lower = UrlParts.asciiLower(url)
            val range = UrlParts.hostRange(lower) ?: return null
            val pageHost = precomputedPageHost ?: pageUrl?.let { page ->
                val pageLower = UrlParts.asciiLower(page)
                UrlParts.hostRange(pageLower)?.let { pageLower.substring(it.first, it.last + 1) }
            }
            return Request(url, lower, range.first, range.last + 1, pageHost, typeMask)
        }

        fun ofPage(pageUrl: String, typeMask: Int): Request? {
            val lower = UrlParts.asciiLower(pageUrl)
            val range = UrlParts.hostRange(lower) ?: return null
            val host = lower.substring(range.first, range.last + 1)
            return Request(pageUrl, lower, range.first, range.last + 1, host, typeMask)
        }
    }
}

/** Rules bucketed by `||host` and by literal token; [generic] holds the rest. */
internal class RuleIndex private constructor(
    private val byHost: HashMap<String, Array<NetworkRule>>,
    private val byToken: HashMap<String, Array<NetworkRule>>,
    private val generic: Array<NetworkRule>,
) {
    fun find(request: Request): NetworkRule? {
        if (byHost.isNotEmpty()) {
            val host = request.host
            var i = 0
            while (i >= 0) {
                byHost[if (i == 0) host else host.substring(i)]?.let { bucket ->
                    for (rule in bucket) if (rule.matches(request)) return rule
                }
                val dot = host.indexOf('.', i)
                i = if (dot < 0) -1 else dot + 1
            }
        }
        if (byToken.isNotEmpty()) {
            val url = request.lowerUrl
            var i = 0
            val n = url.length
            while (i < n) {
                if (!Tokens.isTokenChar(url[i])) {
                    i++
                    continue
                }
                var j = i + 1
                while (j < n && Tokens.isTokenChar(url[j])) j++
                if (j - i >= Tokens.MIN_LENGTH) {
                    byToken[url.substring(i, j)]?.let { bucket ->
                        for (rule in bucket) if (rule.matches(request)) return rule
                    }
                }
                i = j
            }
        }
        for (rule in generic) if (rule.matches(request)) return rule
        return null
    }

    class Builder {
        private val byHost = HashMap<String, MutableList<NetworkRule>>()
        private val byToken = HashMap<String, MutableList<NetworkRule>>()
        private val generic = ArrayList<NetworkRule>()

        fun add(rule: NetworkRule) {
            val host = Tokens.indexableHost(rule)
            if (host != null) {
                byHost.getOrPut(host) { ArrayList(1) }.add(rule)
                return
            }
            val token = Tokens.bestToken(rule)
            if (token != null) {
                byToken.getOrPut(token) { ArrayList(1) }.add(rule)
            } else {
                generic.add(rule)
            }
        }

        fun build(): RuleIndex = RuleIndex(
            HashMap<String, Array<NetworkRule>>(byHost.size * 2).apply {
                byHost.forEach { (k, v) -> put(k, v.toTypedArray()) }
            },
            HashMap<String, Array<NetworkRule>>(byToken.size * 2).apply {
                byToken.forEach { (k, v) -> put(k, v.toTypedArray()) }
            },
            generic.toTypedArray(),
        )
    }
}

internal object Tokens {
    const val MIN_LENGTH = 2

    /** Tokens too common to narrow anything down; used only when nothing better exists. */
    private val WEAK = setOf("http", "https", "www", "com", "net", "org", "js", "html", "php")

    fun isTokenChar(c: Char): Boolean = c in 'a'..'z' || c in '0'..'9' || c == '%'

    /**
     * For `||example.com^…` / `||example.com/…` the full host suffix, looked up by request host
     * suffix. Null when the host part is partial (`||ads.`, `||example.com` alone) or wildcarded.
     */
    fun indexableHost(rule: NetworkRule): String? {
        if (!rule.hostAnchor) return null
        val p = rule.pattern
        var end = 0
        while (end < p.length) {
            val c = p[end]
            if (c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '.' || c in 'A'..'Z') end++ else break
        }
        if (end == 0 || end == p.length && !rule.endAnchor) return null
        if (end < p.length && p[end] != '^' && p[end] != '/' && p[end] != ':') return null
        if (p[end - 1] == '.') return null
        return UrlParts.asciiLower(p.substring(0, end))
    }

    /** Longest literal run that must appear as a whole URL token, or null. */
    fun bestToken(rule: NetworkRule): String? {
        val p = UrlParts.asciiLower(rule.pattern)
        var best: String? = null
        var bestWeak = true
        var i = 0
        while (i < p.length) {
            if (!isTokenChar(p[i])) {
                i++
                continue
            }
            var j = i + 1
            while (j < p.length && isTokenChar(p[j])) j++
            val startOk = if (i == 0) rule.startAnchor || rule.hostAnchor else p[i - 1] != '*'
            val endOk = if (j == p.length) rule.endAnchor else p[j] != '*'
            if (startOk && endOk && j - i >= MIN_LENGTH) {
                val token = p.substring(i, j)
                val weak = token in WEAK
                val better = best == null ||
                    (bestWeak && !weak) ||
                    (bestWeak == weak && token.length > best.length)
                if (better) {
                    best = token
                    bestWeak = weak
                }
            }
            i = j
        }
        return best
    }
}

/** Turns one filter-list line into a [NetworkRule], or null for anything we skip. */
object AbpRuleParser {

    private val TYPE_OPTIONS = mapOf(
        "script" to ResourceType.SCRIPT,
        "image" to ResourceType.IMAGE,
        "stylesheet" to ResourceType.STYLESHEET,
        "css" to ResourceType.STYLESHEET,
        "xmlhttprequest" to ResourceType.XMLHTTPREQUEST,
        "xhr" to ResourceType.XMLHTTPREQUEST,
        "subdocument" to ResourceType.SUBDOCUMENT,
        "frame" to ResourceType.SUBDOCUMENT,
        "media" to ResourceType.MEDIA,
        "font" to ResourceType.FONT,
        "other" to ResourceType.OTHER,
        "object" to ResourceType.OBJECT,
        "object-subrequest" to ResourceType.OBJECT,
        "ping" to ResourceType.PING,
        "beacon" to ResourceType.PING,
        "websocket" to ResourceType.WEBSOCKET,
        "document" to ResourceType.DOCUMENT,
        "doc" to ResourceType.DOCUMENT,
        "elemhide" to ResourceType.ELEMHIDE,
        "ehide" to ResourceType.ELEMHIDE,
        "generichide" to ResourceType.GENERICHIDE,
        "ghide" to ResourceType.GENERICHIDE,
    )

    /** Options that don't change which requests a rule blocks. */
    private val IGNORED_OPTIONS = setOf("collapse", "~collapse", "donottrack", "important")

    fun parse(rawLine: String): NetworkRule? {
        val line = rawLine.trim()
        if (line.isEmpty() || line[0] == '!' || line[0] == '[') return null
        if (line.indexOf(' ') >= 0 || line.indexOf('\t') >= 0) return null
        if (isCosmetic(line)) return null

        var body = line
        val isException = body.startsWith("@@")
        if (isException) body = body.substring(2)

        var typeMask = 0
        var negatedTypes = 0
        var thirdParty = 0
        var matchCase = false
        var include: Array<String>? = null
        var exclude: Array<String>? = null

        val dollar = body.lastIndexOf('$')
        if (dollar >= 0 && !(dollar > 0 && body[0] == '/' && body.endsWith("/"))) {
            val options = body.substring(dollar + 1)
            body = body.substring(0, dollar)
            for (rawOption in options.split(',')) {
                val option = rawOption.trim()
                if (option.isEmpty()) return null
                val eq = option.indexOf('=')
                val name = UrlParts.asciiLower(if (eq >= 0) option.substring(0, eq) else option)
                val value = if (eq >= 0) option.substring(eq + 1) else null
                val negated = name.startsWith("~")
                val bare = name.removePrefix("~")
                val type = TYPE_OPTIONS[bare]
                when {
                    type != null && value == null -> if (negated) negatedTypes = negatedTypes or type else typeMask = typeMask or type
                    (bare == "third-party" || bare == "3p") && value == null -> thirdParty = if (negated) -1 else 1
                    (bare == "first-party" || bare == "1p") && value == null -> thirdParty = if (negated) 1 else -1
                    name == "match-case" && value == null -> matchCase = true
                    (name == "domain" || name == "from") && value != null -> {
                        val inc = ArrayList<String>()
                        val exc = ArrayList<String>()
                        for (raw in value.split('|')) {
                            val d = UrlParts.asciiLower(raw.trim())
                            if (d.isEmpty()) continue
                            // Entity (`example.*`) and regex domains aren't supported.
                            if (d.contains('*') || d.contains('/')) return null
                            if (d.startsWith("~")) exc.add(d.substring(1)) else inc.add(d)
                        }
                        include = inc.takeIf { it.isNotEmpty() }?.toTypedArray()
                        exclude = exc.takeIf { it.isNotEmpty() }?.toTypedArray()
                        if (include == null && exclude == null) return null
                    }
                    name in IGNORED_OPTIONS -> Unit
                    // csp, redirect, rewrite, removeparam, popup, badfilter,
                    // sitekey, header, all, … : not something a request blocker can honour.
                    else -> return null
                }
            }
        }

        // Element hiding can only be switched off (`@@…$elemhide`), not blocked or negated.
        if (negatedTypes and ResourceType.HIDING != 0) return null
        if (!isException && typeMask and ResourceType.HIDING != 0) return null

        val mask = when {
            typeMask != 0 -> typeMask and negatedTypes.inv()
            negatedTypes != 0 -> ResourceType.DEFAULT and negatedTypes.inv()
            else -> ResourceType.DEFAULT
        }
        if (mask == 0) return null

        // Regex rules: skipped (too slow to compile tens of thousands, and rare in practice).
        if (body.length > 2 && body[0] == '/' && body[body.length - 1] == '/') return null

        var hostAnchor = false
        var startAnchor = false
        var endAnchor = false
        if (body.startsWith("||")) {
            hostAnchor = true
            body = body.substring(2)
        } else if (body.startsWith("|")) {
            startAnchor = true
            body = body.substring(1)
        }
        if (body.endsWith("|")) {
            endAnchor = true
            body = body.substring(0, body.length - 1)
        }
        body = collapseStars(body)
        if (body.startsWith("*")) {
            body = body.substring(1)
            hostAnchor = false
            startAnchor = false
        }
        if (body.endsWith("*")) {
            body = body.substring(0, body.length - 1)
            endAnchor = false
        }
        // An empty pattern would hit every request; only keep it when scoped to some sites.
        if (body.isEmpty() && include == null) return null

        return NetworkRule(
            pattern = if (matchCase) body else UrlParts.asciiLower(body),
            hostAnchor = hostAnchor,
            startAnchor = startAnchor,
            endAnchor = endAnchor,
            matchCase = matchCase,
            isException = isException,
            typeMask = mask,
            thirdParty = thirdParty,
            includeDomains = include,
            excludeDomains = exclude,
        )
    }

    /** `##`, `#@#`, `#?#`, `#$#`, `#%#`, `#@?#`, … and uBO `##+js` / `$$` HTML filters. */
    private fun isCosmetic(line: String): Boolean {
        if (line.contains("$$") || line.contains("$@$")) return true
        var i = line.indexOf('#')
        while (i >= 0 && i + 1 < line.length) {
            val next = line[i + 1]
            if (next == '#' || next == '@' || next == '?' || next == '$' || next == '%') return true
            i = line.indexOf('#', i + 1)
        }
        return false
    }

    private fun collapseStars(s: String): String {
        if (!s.contains("**")) return s
        val sb = StringBuilder(s.length)
        for (c in s) if (!(c == '*' && sb.isNotEmpty() && sb[sb.length - 1] == '*')) sb.append(c)
        return sb.toString()
    }
}

object UrlParts {

    /** Lowercases ASCII only, so indices stay aligned with the original string. */
    fun asciiLower(s: String): String {
        var i = 0
        while (i < s.length && s[i] !in 'A'..'Z') i++
        if (i == s.length) return s
        val chars = s.toCharArray()
        while (i < chars.size) {
            val c = chars[i]
            if (c in 'A'..'Z') chars[i] = c + 32
            i++
        }
        return String(chars)
    }

    /** Index range of the host in [url] (no userinfo / port), or null when there is none. */
    fun hostRange(url: String): IntRange? {
        val scheme = url.indexOf("://")
        if (scheme <= 0) return null
        var start = scheme + 3
        var end = url.length
        for (i in start until url.length) {
            val c = url[i]
            if (c == '/' || c == '?' || c == '#') {
                end = i
                break
            }
        }
        val at = url.lastIndexOf('@', end - 1)
        if (at >= start) start = at + 1
        if (start < end && url[start] == '[') {
            val close = url.indexOf(']', start)
            if (close in start until end) end = close + 1
        } else {
            val colon = url.indexOf(':', start)
            if (colon in start until end) end = colon
        }
        if (start >= end) return null
        return start until end
    }

    fun host(url: String?): String? {
        if (url == null) return null
        val lower = asciiLower(url)
        return hostRange(lower)?.let { lower.substring(it.first, it.last + 1) }
    }

    fun isSameOrSubdomain(host: String, domain: String): Boolean =
        host.endsWith(domain) && (host.length == domain.length || host[host.length - domain.length - 1] == '.')

    private val SECOND_LEVEL = setOf(
        "co", "com", "ne", "net", "or", "org", "ac", "ad", "go", "gov", "ed", "edu", "gr", "lg", "mil",
    )

    /**
     * Approximate eTLD+1 without the public suffix list: last two labels, or three under
     * `co.jp`-style ccTLD second levels. IP literals are returned whole.
     */
    fun registrableDomain(host: String): String {
        if (host.startsWith("[") || host.all { it.isDigit() || it == '.' }) return host
        val last = host.lastIndexOf('.')
        if (last <= 0) return host
        val second = host.lastIndexOf('.', last - 1)
        if (second < 0) return host
        val tld = host.substring(last + 1)
        val sld = host.substring(second + 1, last)
        if (tld.length == 2 && sld in SECOND_LEVEL) {
            val third = host.lastIndexOf('.', second - 1)
            return if (third < 0) host else host.substring(third + 1)
        }
        return host.substring(second + 1)
    }
}
