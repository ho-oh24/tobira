package io.github.hooh24.tobira.media

/**
 * With background playback off (#132): the frames of each tab heard playing, to be paused when the
 * tab is left. A removed iframe goes without a word, so a full tab makes room by forgetting the
 * frame silent for longest; those still playing keep reporting.
 */
class UntrackedPlayers<F : Any>(private val maxPerTab: Int = MediaTracker.MAX_FRAMES_PER_TAB) {

    /** Frames and their tabs, the last to report at the end. */
    private val tabs = LinkedHashMap<F, String>()

    fun onReport(tabId: String, frame: F, isPlaying: Boolean) {
        tabs.remove(frame)
        if (!isPlaying) return
        framesOf(tabId).let { frames -> frames.take((frames.size - maxPerTab + 1).coerceAtLeast(0)) }
            .forEach(tabs::remove)
        tabs[frame] = tabId
    }

    /** The one silent for longest first. */
    fun framesOf(tabId: String): List<F> = tabs.filterValues { it == tabId }.keys.toList()

    fun dropTab(tabId: String) {
        tabs.values.removeAll { it == tabId }
    }
}
