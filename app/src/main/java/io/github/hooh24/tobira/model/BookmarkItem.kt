package io.github.hooh24.tobira.model

/** A saved page (#129). The pinned ones are the quick access on the new tab page. */
data class BookmarkItem(
    val url: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** Name of the picture chosen for it (#98), see HomeImages; null shows a letter. */
    val icon: String? = null,
    val pinned: Boolean = false,
)
