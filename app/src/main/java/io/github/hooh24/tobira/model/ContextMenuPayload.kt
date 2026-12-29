package io.github.hooh24.tobira.model

/**
 * Long-press context menu payload.
 * Keeps image src, link href, current page URL (Referer), Cookie, and User-Agent together
 * so a new action (an extension's, for instance) can be added as a single menu item.
 */
data class ContextMenuPayload(
    val imageUrl: String?,
    val linkUrl: String?,
    val pageUrl: String?,
    val cookie: String?,
    val userAgent: String?,
    val pageTitle: String? = null,
    /** Text of the long-pressed link, used as its title when sent to another app (#59). */
    val linkText: String? = null,
    /** The WebView profile of a private tab (#88); get further cookies with `PrivateProfiles.cookieFor`. */
    val privateProfile: String? = null,
) {
    val hasActionableTarget: Boolean
        get() = !imageUrl.isNullOrBlank() || !linkUrl.isNullOrBlank()
}
