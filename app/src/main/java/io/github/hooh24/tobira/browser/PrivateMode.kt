package io.github.hooh24.tobira.browser

import io.github.hooh24.tobira.model.TabState

/** What the screen may give away about private tabs (#88). */
object PrivateMode {

    /**
     * Whether the window has to stay out of screenshots and the recent apps screen: a private tab
     * is on the screen, or the tab list shows one.
     */
    fun isWindowSecret(tabs: List<TabState>, shown: List<TabState>, tabListShown: Boolean): Boolean =
        shown.any { it.isPrivate } || (tabListShown && tabs.any { it.isPrivate })

    /** The tab bar is there with a normal tab in front too, where nothing keeps titles secret. */
    fun hidesTitle(tab: TabState, activeTab: TabState?): Boolean =
        tab.isPrivate && activeTab?.isPrivate != true
}
