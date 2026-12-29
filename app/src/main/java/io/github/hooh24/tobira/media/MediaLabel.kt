package io.github.hooh24.tobira.media

import io.github.hooh24.tobira.browser.UrlResolver
import io.github.hooh24.tobira.model.TabState

/** The words on the notification and the lock screen. They come from the tab, never from a report. */
data class MediaLabel(val title: String, val site: String?) {
    companion object {
        private const val MAX_TITLE = 200

        /** A private tab (#88) shows [privateTitle] and nothing about its page. */
        fun of(tab: TabState, privateTitle: String): MediaLabel {
            if (tab.isPrivate) return MediaLabel(privateTitle, null)
            val site = UrlResolver.extractHost(tab.url)
            return MediaLabel(tab.title.ifBlank { site }.take(MAX_TITLE), site.takeIf { it.isNotBlank() })
        }
    }
}
