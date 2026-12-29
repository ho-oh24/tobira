package io.github.hooh24.tobira.adblock

import org.json.JSONObject

/**
 * One element-hiding rule (#91): `domains##selector`, or the exception `domains#@#selector`.
 * Both domain arrays null = every site.
 */
internal class CosmeticRule(
    val selector: String,
    val isException: Boolean,
    val includeDomains: Array<String>?,
    val excludeDomains: Array<String>?,
) {
    fun appliesTo(host: String): Boolean = DomainScope.matches(host, includeDomains, excludeDomains)
}

/**
 * Turns one filter-list line into a [CosmeticRule], or null for anything we skip: network rules,
 * extended syntax (`#?#`, `#$#`, `##+js()`, `:has-text()`, …) and selectors that could break out
 * of their own CSS rule and damage the rest of the stylesheet.
 */
internal object CosmeticRuleParser {

    /** Pseudo-classes only content blockers understand; `:has()`, `:is()` and `:not()` are native. */
    private val PROCEDURAL = listOf(
        ":-abp-", ":has-text(", ":contains(", ":xpath(", ":upward(", ":nth-ancestor(", ":others(",
        ":remove(", ":remove-attr(", ":remove-class(", ":style(", ":matches-css", ":matches-path(",
        ":matches-attr(", ":matches-prop", ":matches-media(", ":min-text-length(", ":watch-attr",
        ":if(", ":if-not(", ":properties(", "[-ext-", "[-abp-",
    )

    fun parse(rawLine: String): CosmeticRule? {
        val line = rawLine.trim()
        if (line.isEmpty() || line[0] == '!' || line[0] == '[') return null
        val marker = markerIndex(line)
        if (marker < 0) return null
        val isException = line.startsWith("#@#", marker)
        if (!isException && !line.startsWith("##", marker)) return null
        val selector = line.substring(marker + if (isException) 3 else 2).trim()
        if (!isSupported(selector)) return null

        val include = ArrayList<String>(1)
        val exclude = ArrayList<String>(0)
        if (marker > 0) {
            for (raw in line.substring(0, marker).split(',')) {
                val domain = UrlParts.asciiLower(raw.trim())
                if (domain.isEmpty()) continue
                val negated = domain[0] == '~'
                val name = if (negated) domain.substring(1) else domain
                // Entity (`example.*`) and regex domains aren't supported.
                if (!isPlainDomain(name)) return null
                if (negated) exclude.add(name) else include.add(name)
            }
            if (include.isEmpty() && exclude.isEmpty()) return null
        }
        return CosmeticRule(
            selector = selector,
            isException = isException,
            includeDomains = include.takeIf { it.isNotEmpty() }?.toTypedArray(),
            excludeDomains = exclude.takeIf { it.isNotEmpty() }?.toTypedArray(),
        )
    }

    /** Where the first `##`-like separator starts (including the kinds we skip), or -1. */
    private fun markerIndex(line: String): Int {
        var i = line.indexOf('#')
        while (i >= 0 && i + 1 < line.length) {
            val next = line[i + 1]
            if (next == '#' || next == '@' || next == '?' || next == '$' || next == '%') return i
            i = line.indexOf('#', i + 1)
        }
        return -1
    }

    private fun isPlainDomain(name: String): Boolean =
        name.isNotEmpty() && name.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }

    private fun isSupported(selector: String): Boolean {
        if (selector.isEmpty()) return false
        if (isPlainSelector(selector)) return true
        // `+js(…)` scriptlets, `^…` HTML filters and at-rules.
        if (selector[0] == '+' || selector[0] == '^' || selector[0] == '@') return false
        if (selector.contains("</style", ignoreCase = true)) return false
        if (PROCEDURAL.any { selector.contains(it, ignoreCase = true) }) return false
        return isSelfContained(selector)
    }

    /**
     * True for a lone `.class` or `#id`, certain to be valid CSS. Only these share one rule with
     * others, because a single invalid selector voids the whole rule it is in.
     */
    fun isPlainSelector(s: String): Boolean {
        if (s.length < 2 || (s[0] != '.' && s[0] != '#')) return false
        val start = if (s[1] == '-') 2 else 1
        if (start >= s.length) return false
        val first = s[start]
        if (!isAsciiLetter(first) && first != '_' && !(first == '-' && start == 2)) return false
        for (i in start + 1 until s.length) {
            val c = s[i]
            if (!isAsciiLetter(c) && c !in '0'..'9' && c != '_' && c != '-') return false
        }
        return true
    }

    private fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    /** No braces, line breaks or comments, and every quote and bracket is closed. */
    private fun isSelfContained(s: String): Boolean {
        val closers = StringBuilder()
        var quote = '\u0000'
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '{' || c == '}' || c == '\n' || c == '\r' || c == '\u000C') return false
            when {
                c == '\\' -> {
                    val next = if (i + 1 < s.length) s[i + 1] else return false
                    if (next == '{' || next == '}' || next == '\n' || next == '\r' || next == '\u000C') return false
                    i++
                }
                quote != '\u0000' -> if (c == quote) quote = '\u0000'
                c == '"' || c == '\'' -> quote = c
                c == '(' -> closers.append(')')
                c == '[' -> closers.append(']')
                c == ')' || c == ']' -> {
                    if (closers.isEmpty() || closers[closers.length - 1] != c) return false
                    closers.setLength(closers.length - 1)
                }
                c == '/' && i + 1 < s.length && s[i + 1] == '*' -> return false
            }
            i++
        }
        return quote == '\u0000' && closers.isEmpty()
    }
}

/** A part of a stylesheet, with the forms of it that take long to make kept for the next page. */
internal class CssText(val text: String) {
    /** As a JavaScript string literal. */
    val quoted: String by lazy { JSONObject.quote(text) }

    companion object {
        val EMPTY = CssText("")
    }
}

/**
 * The stylesheet for one page: [generic] followed by [specific]. Nearly all of it is [generic],
 * which most pages share.
 */
class CosmeticCss internal constructor(
    internal val generic: CssText,
    internal val specific: CssText,
) {
    internal val isEmpty: Boolean get() = generic.text.isEmpty() && specific.text.isEmpty()

    /** Tells stylesheets apart. Strings remember their hash code, so repeating this is cheap. */
    internal val key: String
        get() = "${generic.text.length}-${generic.text.hashCode()}-${specific.text.length}-${specific.text.hashCode()}"

    override fun toString(): String = generic.text + specific.text
}

/**
 * Element-hiding rules prepared for lookup by page host. The stylesheet of the rules for every
 * site (tens of thousands in EasyList) is written once in [Builder.build]; a page that is exempt
 * from some of them only rewrites the chunks those are in. Rules for certain sites are bucketed
 * by domain, so a page looks at one bucket per label of its host. Immutable once built, but for
 * the stylesheet of the latest page, which is asked for twice per load.
 */
internal class CosmeticIndex private constructor(
    /** Selectors for every site, [CHUNK_SIZE] to a chunk. */
    private val generic: Array<String>,
    private val genericCss: CssText,
    /** Offset in [genericCss] where each chunk ends. */
    private val chunkEnds: IntArray,
    /** Index in [generic] of the selectors some exception names. */
    private val genericPositions: HashMap<String, Int>,
    /** `~site##selector` rules by index in [generic], unless a plain `##selector` exists too. */
    private val restricted: HashMap<Int, List<CosmeticRule>>,
    /** Keys of [restricted] by the domains they leave out. */
    private val restrictedByDomain: HashMap<String, List<Int>>,
    private val hidingByDomain: HashMap<String, List<CosmeticRule>>,
    private val exceptionsByDomain: HashMap<String, List<CosmeticRule>>,
    /** `~site#@#selector`: exceptions everywhere but on some sites. Very rare. */
    private val broadExceptions: List<CosmeticRule>,
) {
    val isEmpty: Boolean get() = generic.isEmpty() && hidingByDomain.isEmpty()

    private class Page(val host: String, val includeGeneric: Boolean, val css: CosmeticCss)

    @Volatile
    private var latest: Page? = null

    /** The stylesheet for a page on [host] (lowercase); empty when nothing is to be hidden. */
    fun css(host: String, includeGeneric: Boolean): CosmeticCss {
        latest?.let { if (it.host == host && it.includeGeneric == includeGeneric) return it.css }
        return build(host, includeGeneric).also { latest = Page(host, includeGeneric, it) }
    }

    private fun build(host: String, includeGeneric: Boolean): CosmeticCss {
        val exceptions = HashSet<String>()
        forEachSuffix(host) { domain ->
            exceptionsByDomain[domain]?.forEach { if (it.appliesTo(host)) exceptions.add(it.selector) }
        }
        broadExceptions.forEach { if (it.appliesTo(host)) exceptions.add(it.selector) }

        val specific = LinkedHashSet<String>()
        forEachSuffix(host) { domain ->
            hidingByDomain[domain]?.forEach {
                if (it.selector !in exceptions && it.appliesTo(host)) specific.add(it.selector)
            }
        }

        val genericPart = if (includeGeneric) genericCssFor(host, exceptions) else CssText.EMPTY
        if (specific.isEmpty()) return CosmeticCss(genericPart, CssText.EMPTY)
        val out = StringBuilder(specific.size * 64)
        appendRules(out, specific)
        return CosmeticCss(genericPart, CssText(out.toString()))
    }

    private fun genericCssFor(host: String, exceptions: Set<String>): CssText {
        val removed = HashSet<Int>()
        for (selector in exceptions) genericPositions[selector]?.let { removed.add(it) }
        forEachSuffix(host) { domain ->
            restrictedByDomain[domain]?.forEach { index ->
                if (restricted[index].orEmpty().none { it.appliesTo(host) }) removed.add(index)
            }
        }
        if (removed.isEmpty()) return genericCss

        val dirtyChunks = removed.mapTo(HashSet()) { it / CHUNK_SIZE }
        val out = StringBuilder(genericCss.text.length)
        var start = 0
        for (chunk in chunkEnds.indices) {
            val end = chunkEnds[chunk]
            if (chunk in dirtyChunks) {
                val first = chunk * CHUNK_SIZE
                val last = minOf(first + CHUNK_SIZE, generic.size)
                appendRules(out, (first until last).filter { it !in removed }.map { generic[it] })
            } else {
                out.append(genericCss.text, start, end)
            }
            start = end
        }
        return CssText(out.toString())
    }

    class Builder {
        private val hiding = ArrayList<CosmeticRule>()
        private val exceptions = ArrayList<CosmeticRule>()

        fun add(rule: CosmeticRule) {
            if (rule.isException) exceptions.add(rule) else hiding.add(rule)
        }

        fun build(): CosmeticIndex {
            val excepted = exceptions.mapTo(HashSet()) { it.selector }
            // `#@#selector` without domains cancels the selector on every site.
            val cancelled = exceptions
                .filter { it.includeDomains == null && it.excludeDomains == null }
                .mapTo(HashSet()) { it.selector }

            // Selector -> its `~site##` rules, or an empty list once a plain `##` rule is seen.
            val genericRules = LinkedHashMap<String, List<CosmeticRule>>()
            val hidingByDomain = HashMap<String, MutableList<CosmeticRule>>()
            for (rule in hiding) {
                if (rule.selector in cancelled) continue
                val domains = rule.includeDomains
                if (domains != null) {
                    for (d in domains) hidingByDomain.getOrPut(d) { ArrayList(1) }.add(rule)
                    continue
                }
                val known = genericRules[rule.selector]
                genericRules[rule.selector] = when {
                    rule.excludeDomains == null || known?.isEmpty() == true -> emptyList()
                    known == null -> listOf(rule)
                    else -> known + rule
                }
            }

            val generic = genericRules.keys.toTypedArray()
            val positions = HashMap<String, Int>()
            val restricted = HashMap<Int, List<CosmeticRule>>()
            val restrictedByDomain = HashMap<String, MutableList<Int>>()
            var index = 0
            for ((selector, rules) in genericRules) {
                if (selector in excepted) positions[selector] = index
                if (rules.isNotEmpty()) {
                    restricted[index] = rules
                    for (rule in rules) {
                        rule.excludeDomains?.forEach { restrictedByDomain.getOrPut(it) { ArrayList(1) }.add(index) }
                    }
                }
                index++
            }

            val css = StringBuilder()
            val chunkEnds = IntArray((generic.size + CHUNK_SIZE - 1) / CHUNK_SIZE)
            for (chunk in chunkEnds.indices) {
                val first = chunk * CHUNK_SIZE
                appendRules(css, generic.asList().subList(first, minOf(first + CHUNK_SIZE, generic.size)))
                chunkEnds[chunk] = css.length
            }

            val exceptionsByDomain = HashMap<String, MutableList<CosmeticRule>>()
            val broad = ArrayList<CosmeticRule>()
            for (rule in exceptions) {
                if (rule.selector in cancelled) continue
                val domains = rule.includeDomains
                if (domains == null) {
                    broad.add(rule)
                } else {
                    for (d in domains) exceptionsByDomain.getOrPut(d) { ArrayList(1) }.add(rule)
                }
            }

            return CosmeticIndex(
                generic = generic,
                // Quoted here already, on the thread building the index rather than the main one.
                genericCss = CssText(css.toString()).also { it.quoted },
                chunkEnds = chunkEnds,
                genericPositions = positions,
                restricted = restricted,
                restrictedByDomain = HashMap<String, List<Int>>(restrictedByDomain),
                hidingByDomain = HashMap<String, List<CosmeticRule>>(hidingByDomain),
                exceptionsByDomain = HashMap<String, List<CosmeticRule>>(exceptionsByDomain),
                broadExceptions = broad,
            )
        }
    }

    companion object {
        const val CHUNK_SIZE = 256
        private const val HIDE = "{display:none!important}\n"

        /** Plain selectors share one rule; the others get their own so an invalid one stays harmless. */
        private fun appendRules(out: StringBuilder, selectors: Collection<String>) {
            var grouped = false
            for (s in selectors) {
                if (!CosmeticRuleParser.isPlainSelector(s)) continue
                if (grouped) out.append(',')
                out.append(s)
                grouped = true
            }
            if (grouped) out.append(HIDE)
            for (s in selectors) {
                if (!CosmeticRuleParser.isPlainSelector(s)) out.append(s).append(HIDE)
            }
        }

        /** `a.b.com`, `b.com`, `com`. */
        private inline fun forEachSuffix(host: String, action: (String) -> Unit) {
            var i = 0
            while (i >= 0) {
                action(if (i == 0) host else host.substring(i))
                val dot = host.indexOf('.', i)
                i = if (dot < 0) -1 else dot + 1
            }
        }
    }
}
