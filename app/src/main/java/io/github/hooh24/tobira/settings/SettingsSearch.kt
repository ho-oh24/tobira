package io.github.hooh24.tobira.settings

import java.text.Normalizer

/** Finds settings whose texts have every word of a query (#131). */
object SettingsSearch {
    /** Also the full-width one Japanese keyboards type. */
    private val SPACES = Regex("[\\s\\u3000]+")

    /** Empty for a blank query. */
    fun words(query: String): List<String> = fold(query).split(SPACES).filter { it.isNotEmpty() }

    /** [texts] are the label, the explanation and the heading of one setting. */
    fun matches(words: List<String>, texts: List<String>): Boolean {
        val folded = texts.map(::fold)
        return words.all { word -> folded.any { word in it } }
    }

    /** Ignores case, full or half width, and katakana or hiragana. */
    private fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
            .map { if (it in '\u30A1'..'\u30F6') it - 0x60 else it }
            .joinToString("")
}
