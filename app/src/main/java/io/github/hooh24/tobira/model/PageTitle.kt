package io.github.hooh24.tobira.model

/** Cleans up page titles. */
object PageTitle {

    /** What `document.title = x` leaves behind when a page's script assigns a missing value (#80). */
    private val JUNK = setOf("false", "undefined", "null", "NaN", "[object Object]")

    /** [raw] trimmed, or "" when it is no real title. */
    fun clean(raw: String?): String {
        val title = raw?.trim().orEmpty()
        return if (title in JUNK) "" else title
    }
}
