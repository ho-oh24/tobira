package io.github.hooh24.tobira.ui

/**
 * Keeps when each tab was last looked at (#119), for swiping through them in that order.
 *
 * Tabs swiped to one after another do not count as looked at yet: the order would change under the
 * finger, and a second swipe back would only return to the first tab. The one it ends at counts once
 * the page is used ([onUsed]) or another tab is chosen in some other way ([onChosen]).
 */
class TabViewOrder(
    private val now: () -> Long = System::currentTimeMillis,
    /** The highest time any tab has. */
    private val latest: () -> Long,
    private val setViewedAt: (tabId: String, time: Long) -> Unit,
) {
    private var swipedTo: String? = null

    fun onSwipedTo(tabId: String) {
        swipedTo = tabId
    }

    /** Returns whether anything changed. */
    fun onUsed(): Boolean {
        val tabId = swipedTo ?: return false
        swipedTo = null
        view(tabId)
        return true
    }

    fun onChosen(tabId: String) {
        onUsed()
        view(tabId)
    }

    /** Two in the same millisecond still have an order, and so has everything once the clock was set back. */
    private fun view(tabId: String) {
        setViewedAt(tabId, maxOf(now(), latest() + 1))
    }
}
