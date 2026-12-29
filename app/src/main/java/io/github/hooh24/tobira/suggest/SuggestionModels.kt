package io.github.hooh24.tobira.suggest

import androidx.annotation.DrawableRes

enum class SuggestionSource {
    QUICK_ACCESS,
    BOOKMARK,
    EXTENSION,
    HISTORY,
}

/** One local page that can be suggested; [lastUsedAt] is ms epoch (0 if unknown). */
data class SuggestionCandidate(
    val url: String,
    val title: String,
    val source: SuggestionSource,
    val lastUsedAt: Long = 0L,
    /** Icon for [SuggestionSource.EXTENSION]; the browser's own sources have theirs. */
    @DrawableRes val icon: Int = 0,
)

/**
 * A row in the address bar suggestion list. Kept sealed so other row kinds can be inserted ahead
 * of the page matches, e.g. "search this input with engine X" / "open as-is" for #5.
 */
sealed interface SuggestionRow {
    /** Identity for diffing/stable ids. */
    val key: String

    data class Page(
        val url: String,
        val title: String,
        val source: SuggestionSource,
        val score: Int,
        @DrawableRes val icon: Int = 0,
    ) : SuggestionRow {
        override val key: String get() = "page:$url"
    }

    /** `<keyword> <query>` matched a search engine (#5): runs [query] on [engineName]. */
    data class EngineSearch(
        val engineName: String,
        val query: String,
        val url: String,
    ) : SuggestionRow {
        override val key: String get() = "engine:$url"
    }
}
