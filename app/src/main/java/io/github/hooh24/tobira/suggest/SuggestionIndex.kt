package io.github.hooh24.tobira.suggest

/**
 * Immutable, pre-normalized set of local candidates (history / bookmarks / extensions) with
 * substring matching on title and URL. Domain prefix matches ("git" -> github.com) rank highest,
 * root pages beat deep links on the same host, and duplicates across sources collapse into one row.
 *
 * Pure Kotlin so it can be unit tested and run off the main thread.
 */
class SuggestionIndex(candidates: List<SuggestionCandidate>) {

    private class Entry(
        val candidate: SuggestionCandidate,
        /** Lowercased URL without scheme and leading "www.". */
        val body: String,
        /** Lowercased host without "www." and port. */
        val host: String,
        val isRoot: Boolean,
        val titleLower: String,
        val dedupeKey: String,
    )

    private val entries: List<Entry> = candidates.mapNotNull { c ->
        val url = c.url.trim()
        if (url.isEmpty()) return@mapNotNull null
        val body = stripSchemeAndWww(url.lowercase())
        val hostEnd = body.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) body.length else it }
        val authority = body.substring(0, hostEnd)
        val host = authority.substringAfterLast('@').substringBefore(':').removePrefix("www.")
        val rest = body.substring(hostEnd)
        Entry(
            candidate = c,
            body = body,
            host = host,
            isRoot = rest.isEmpty() || rest == "/",
            titleLower = c.title.trim().lowercase(),
            dedupeKey = body.trimEnd('/'),
        )
    }

    val size: Int get() = entries.size

    fun query(input: String, limit: Int = DEFAULT_LIMIT): List<SuggestionRow.Page> {
        val q = input.trim().lowercase()
        if (q.isEmpty() || limit <= 0) return emptyList()
        val tokens = q.split(WHITESPACE).filter { it.isNotEmpty() }
        val qBody = stripSchemeAndWww(q)
        if (qBody.isEmpty()) return emptyList()

        val best = HashMap<String, Pair<Entry, Int>>()
        for (e in entries) {
            val s = if (tokens.size > 1) scoreMultiToken(e, tokens) else scoreSingle(e, q, qBody)
            if (s <= 0) continue
            val total = s + sourceBonus(e.candidate.source) - (e.body.length.coerceAtMost(100) / 10)
            val prev = best[e.dedupeKey]
            if (prev == null || isBetter(e, total, prev.first, prev.second)) {
                best[e.dedupeKey] = e to total
            }
        }

        return best.values
            .sortedWith(
                compareByDescending<Pair<Entry, Int>> { it.second }
                    .thenByDescending { it.first.candidate.lastUsedAt }
                    .thenBy { it.first.body.length },
            )
            .take(limit)
            .map { (e, score) ->
                SuggestionRow.Page(
                    url = e.candidate.url.trim(),
                    title = bestTitle(e),
                    source = e.candidate.source,
                    score = score,
                    icon = e.candidate.icon,
                )
            }
    }

    private fun isBetter(e: Entry, score: Int, prev: Entry, prevScore: Int): Boolean {
        if (score != prevScore) return score > prevScore
        return e.candidate.lastUsedAt > prev.candidate.lastUsedAt
    }

    /** Use the winner's title unless it is blank or just the URL; then any other duplicate's. */
    private fun bestTitle(winner: Entry): String {
        if (hasRealTitle(winner)) return winner.candidate.title.trim()
        return entries.firstOrNull { it.dedupeKey == winner.dedupeKey && hasRealTitle(it) }
            ?.candidate?.title?.trim()
            ?: ""
    }

    private fun hasRealTitle(e: Entry): Boolean {
        val t = e.candidate.title.trim()
        return t.isNotEmpty() && t != e.candidate.url.trim()
    }

    private fun scoreSingle(e: Entry, q: String, qBody: String): Int {
        var s = 0
        if (e.host.startsWith(qBody)) {
            s = maxOf(s, SCORE_HOST_PREFIX + (if (e.isRoot) BONUS_ROOT else 0) + (if (e.host == qBody) BONUS_EXACT_HOST else 0))
        } else if (e.body.startsWith(qBody)) {
            s = maxOf(s, SCORE_URL_PREFIX)
        } else if (hostLabelStartsWith(e.host, qBody)) {
            s = maxOf(s, SCORE_HOST_LABEL_PREFIX + (if (e.isRoot) BONUS_ROOT_LABEL else 0))
        }
        val t = e.titleLower
        val idx = t.indexOf(q)
        if (idx == 0) {
            s = maxOf(s, SCORE_TITLE_PREFIX)
        } else if (idx > 0) {
            s = maxOf(s, if (!t[idx - 1].isLetterOrDigit()) SCORE_TITLE_WORD else SCORE_TITLE_CONTAINS)
        }
        if (s == 0 && e.body.contains(qBody)) {
            s = SCORE_URL_CONTAINS
        }
        return s
    }

    private fun scoreMultiToken(e: Entry, tokens: List<String>): Int {
        for (token in tokens) {
            if (!e.titleLower.contains(token) && !e.body.contains(token)) return 0
        }
        return SCORE_MULTI_TOKEN + if (e.host.startsWith(tokens.first())) BONUS_MULTI_HOST else 0
    }

    private fun hostLabelStartsWith(host: String, q: String): Boolean {
        var i = host.indexOf('.')
        while (i >= 0 && i + 1 < host.length) {
            if (host.startsWith(q, i + 1)) return true
            i = host.indexOf('.', i + 1)
        }
        return false
    }

    private fun sourceBonus(source: SuggestionSource): Int = when (source) {
        SuggestionSource.QUICK_ACCESS -> 80
        SuggestionSource.BOOKMARK -> 60
        SuggestionSource.EXTENSION -> 40
        SuggestionSource.HISTORY -> 0
    }

    companion object {
        const val DEFAULT_LIMIT = 6

        private const val SCORE_HOST_PREFIX = 1000
        private const val BONUS_ROOT = 150
        private const val BONUS_EXACT_HOST = 50
        private const val SCORE_URL_PREFIX = 800
        private const val SCORE_HOST_LABEL_PREFIX = 600
        private const val BONUS_ROOT_LABEL = 100
        private const val SCORE_TITLE_PREFIX = 500
        private const val SCORE_TITLE_WORD = 400
        private const val SCORE_TITLE_CONTAINS = 300
        private const val SCORE_MULTI_TOKEN = 250
        private const val BONUS_MULTI_HOST = 100
        private const val SCORE_URL_CONTAINS = 200

        private val WHITESPACE = Regex("\\s+")

        internal fun stripSchemeAndWww(lower: String): String {
            val noScheme = when {
                lower.startsWith("https://") -> lower.substring(8)
                lower.startsWith("http://") -> lower.substring(7)
                else -> lower
            }
            return noScheme.removePrefix("www.")
        }
    }
}
