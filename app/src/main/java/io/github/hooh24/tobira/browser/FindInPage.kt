package io.github.hooh24.tobira.browser

/** Pure display rules of find in page (#85). Ordinals are 0-based, as WebView reports them. */
object FindInPage {

    /** "3/12", "0/0" without a match, or nothing while there is no query. */
    fun countText(query: String, activeMatchOrdinal: Int, numberOfMatches: Int): String = when {
        query.isEmpty() -> ""
        numberOfMatches <= 0 -> "0/0"
        else -> "${activeMatchOrdinal + 1}/$numberOfMatches"
    }

    fun canMove(query: String, numberOfMatches: Int): Boolean = query.isNotEmpty() && numberOfMatches > 0
}
