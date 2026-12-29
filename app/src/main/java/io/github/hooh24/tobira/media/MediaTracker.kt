package io.github.hooh24.tobira.media

/**
 * Decides which player the one media notification is for (#132): the one that started last, for as
 * long as it plays, or is paused and may go on. Frames are told apart by identity. Times are
 * milliseconds of a clock that stands still while the device sleeps, as the pages do.
 */
class MediaTracker {

    data class FrameKey(val tabId: String, val frame: Any)

    class Entry(
        val report: MediaReport,
        val reportedAt: Long,
        /** When it last went from playing to paused or back. */
        val changedAt: Long,
    )

    private val frames = LinkedHashMap<FrameKey, Entry>()

    var currentKey: FrameKey? = null
        private set
    val current: Entry? get() = currentKey?.let { frames[it] }
    val currentTab: String? get() = currentKey?.tabId

    /**
     * Takes in a report. With [mayStart] off, for a tab that is not on the screen, nothing new
     * starts there, except that the tab being played may go on to its next player.
     */
    fun onReport(key: FrameKey, report: MediaReport, mayStart: Boolean, now: Long) {
        if (report.state == MediaReport.State.GONE) {
            remove(key, now)
            return
        }
        val known = frames[key]
        val starts = report.isPlaying && known?.report?.isPlaying != true
        // Players that never played are of no interest.
        if (known == null && !starts) return
        if (starts && !mayStart && key.tabId != currentTab) return
        if (known == null && framesOf(key.tabId).size >= MAX_FRAMES_PER_TAB) return

        val changed = known == null || known.report.isPlaying != report.isPlaying
        frames[key] = Entry(report, now, if (changed) now else known!!.changedAt)
        if (starts) {
            currentKey = key
        } else if (key == currentKey && !report.isPlaying) {
            // Another one may still be going.
            latestPlaying(now)?.let { currentKey = it }
        }
    }

    fun framesOf(tabId: String): List<FrameKey> = frames.keys.filter { it.tabId == tabId }

    /** Forgets a tab that is gone, on another page, or stopped. */
    fun dropTab(tabId: String, now: Long) {
        frames.keys.removeAll { it.tabId == tabId }
        if (currentTab == tabId) currentKey = latestPlaying(now)
    }

    /** Gives up on a player gone without a word (a removed iframe), or paused for too long. */
    fun expire(now: Long) {
        val key = currentKey ?: return
        if (now < (expiresAt() ?: return)) return
        if (current?.report?.isPlaying == true) remove(key, now) else dropTab(key.tabId, now)
    }

    /** When [expire] has something to do, or null. */
    fun expiresAt(): Long? = current?.let {
        if (it.report.isPlaying) it.reportedAt + SILENCE_LIMIT_MS else it.changedAt + PAUSED_LIMIT_MS
    }

    private fun remove(key: FrameKey, now: Long) {
        frames.remove(key)
        if (key == currentKey) currentKey = latestPlaying(now)
    }

    private fun latestPlaying(now: Long): FrameKey? = frames.entries
        .filter { it.value.report.isPlaying && now - it.value.reportedAt < SILENCE_LIMIT_MS }
        .maxByOrNull { it.value.changedAt }
        ?.key

    companion object {
        /** Pages report every [MediaPageScript.HEARTBEAT_MS] while playing. */
        const val SILENCE_LIMIT_MS = 30_000L
        /** As long as Media3 keeps its service for a paused player. */
        const val PAUSED_LIMIT_MS = 10 * 60_000L
        const val MAX_FRAMES_PER_TAB = 16
    }
}
