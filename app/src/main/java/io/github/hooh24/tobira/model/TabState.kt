package io.github.hooh24.tobira.model

import android.graphics.Bitmap
import java.util.UUID

data class TabState(
    val id: String = UUID.randomUUID().toString(),
    var url: String = "",
    var title: String = "",
    var desktopMode: Boolean = false,
    var favicon: Bitmap? = null,
    var isLoading: Boolean = false,
    var progress: Int = 0,
    var lastAccessedAt: Long = System.currentTimeMillis(),
    /**
     * Opened by the page (window.open / target=_blank) and still waiting for its first URL.
     * Such a tab must not flash the new tab page meanwhile (#27).
     */
    var openedByPage: Boolean = false,
    /**
     * A private tab (#88): nothing about it may reach the disk, another app or a normal tab unless
     * the user asks for it. Never changes; tabs opened from the page inherit it.
     */
    val isPrivate: Boolean = false,
    /** When the tab was last looked at (#119), kept by [io.github.hooh24.tobira.ui.TabViewOrder]. */
    var viewedAt: Long = System.currentTimeMillis(),
) {
    fun displayTitle(emptyLabel: String): String {
        if (title.isNotBlank()) return title
        if (url.isNotBlank()) return url.removePrefix("https://").removePrefix("http://").trimEnd('/')
        return emptyLabel
    }
}

data class PersistedTab(
    val id: String,
    val url: String,
    val title: String,
    val desktopMode: Boolean,
    /** 0 if it was saved before that was kept. */
    val viewedAt: Long = 0,
)

data class PersistedTabsSnapshot(
    val tabs: List<PersistedTab>,
    val activeIndex: Int,
)
