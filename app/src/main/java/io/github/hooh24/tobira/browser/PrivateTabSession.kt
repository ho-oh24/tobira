package io.github.hooh24.tobira.browser

import java.util.UUID

/**
 * Which private tabs (#88) are open, and the WebView profile they share. The first tab starts a new
 * profile and the last one to go ends it. Tabs count, not WebViews: a tab whose WebView was released
 * to save memory still belongs to the session.
 */
class PrivateTabSession(
    private val onStart: (profile: String) -> Unit,
    /** The WebViews of the session must be destroyed by now. */
    private val onEnd: (profile: String) -> Unit,
) {
    private val tabIds = HashSet<String>()
    private var profile: String? = null

    /** The profile for the WebView of private tab [tabId]. */
    fun join(tabId: String): String {
        tabIds.add(tabId)
        return profile ?: newProfileName().also {
            profile = it
            onStart(it)
        }
    }

    /** [tabId] is gone for good; does nothing for a tab that never joined. */
    fun leave(tabId: String) {
        if (tabIds.remove(tabId) && tabIds.isEmpty()) end()
    }

    fun end() {
        tabIds.clear()
        val ended = profile ?: return
        profile = null
        onEnd(ended)
    }

    companion object {
        private const val PROFILE_PREFIX = "private-"

        /**
         * A new name every time: WebView refuses to delete a profile this process has used, so the
         * next session must not get hold of the last one's.
         */
        private fun newProfileName(): String = PROFILE_PREFIX + UUID.randomUUID()

        /** The profiles among [names] that earlier sessions left behind. */
        fun leftovers(names: Collection<String>, active: Set<String>): List<String> =
            names.filter { it.startsWith(PROFILE_PREFIX) && it !in active }
    }
}
