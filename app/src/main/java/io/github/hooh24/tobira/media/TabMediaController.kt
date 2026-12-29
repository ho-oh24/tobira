package io.github.hooh24.tobira.media

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.WebView
import androidx.core.content.ContextCompat
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.hooh24.tobira.MainActivity
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.model.TabState
import kotlin.math.abs

/**
 * Lets the tab that plays something go on in the background, with controls in the notification and
 * on the lock screen (#132). Main thread only.
 *
 * WebView already handles audio focus: it pauses, ducks and resumes the page, which reports that
 * like any other pause. It does nothing when headphones are unplugged, so that is done here.
 */
class TabMediaController(
    private val context: Context,
    private val isEnabled: () -> Boolean,
    private val host: Host,
) {
    interface Host {
        fun tab(tabId: String): TabState?
        /** On the screen, with the app in front. */
        fun isTabShown(tabId: String): Boolean
        /** [current] must be kept from pausing from now on, and [previous] no longer. */
        fun onMediaTabChanged(previous: String?, current: String?)
    }

    /** Has a new language at once, while the activity gets it when it comes back to the front (#90). */
    private val texts: Context = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val tracker = MediaTracker()
    private val expireRunnable = Runnable { update { tracker.expire(it) } }
    private val publishRunnable = Runnable { publish() }
    private var lastPublishAt = 0L

    private var session: MediaSession? = null
    private var published: Published? = null
    /** What [session] was last given; it works out the position from there. */
    private var sessionState: Published? = null

    /** The tab stopped last: its reports still under way must not bring the notification back. */
    private var stoppedTab: String? = null
    private var stoppedAt = 0L

    /** With the setting off: frames heard playing, and their tabs, to be paused when left. */
    private val untracked = UntrackedPlayers<JavaScriptReplyProxy>()

    private class Published(val label: MediaLabel, val report: MediaReport, val at: Long)

    /** The tab being played, or paused from the notification. */
    val mediaTabId: String? get() = tracker.currentTab

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) sendToPlayer(MediaPageScript.PAUSE)
        }
    }

    // --- Pages --------------------------------------------------------------------------------

    /** Has to come before [webView] loads anything. [pageUrl] is the page it shows. */
    fun attach(webView: WebView, tabId: String, pageUrl: () -> String?) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        ) {
            return
        }
        // Embedded players sit in frames of any site.
        val everywhere = setOf("*")
        WebViewCompat.addWebMessageListener(
            webView,
            MediaPageScript.JS_NAME,
            everywhere,
        ) { _, message, sourceOrigin, isMainFrame, replyProxy ->
            if (message.type == WebMessageCompat.TYPE_STRING &&
                MediaOrigin.accepts(sourceOrigin.toString(), isMainFrame, pageUrl())
            ) {
                onReport(tabId, replyProxy, message.data)
            }
        }
        WebViewCompat.addDocumentStartJavaScript(webView, MediaPageScript.SOURCE, everywhere)
    }

    private fun onReport(tabId: String, frame: JavaScriptReplyProxy, data: String?) {
        // Late words from a tab that is gone.
        if (host.tab(tabId) == null) return
        val report = MediaReport.parse(data) ?: return
        if (!isEnabled()) {
            onSettingsChanged()
            untracked.onReport(tabId, frame, report.isPlaying)
            return
        }
        update { now ->
            val justStopped = tabId == stoppedTab && now - stoppedAt < STOP_SETTLE_MS
            tracker.onReport(
                MediaTracker.FrameKey(tabId, frame),
                report,
                mayStart = host.isTabShown(tabId) && !justStopped,
                now = now,
            )
        }
    }

    // --- Tabs ---------------------------------------------------------------------------------

    /** [tabId] is leaving the screen. Returns true if it goes on playing and must not be paused. */
    fun onTabLeft(tabId: String): Boolean {
        if (tabId == tracker.currentTab && tracker.current?.report?.isPlaying == true && isEnabled()) return true
        // WebView.onPause() leaves sound on.
        if (!isEnabled()) pausePlayers(tabId)
        forgetTab(tabId)
        return false
    }

    /** For a tab on a new page, or whose WebView is going away. */
    fun forgetTab(tabId: String) {
        untracked.dropTab(tabId)
        update { tracker.dropTab(tabId, it) }
    }

    /** Pauses whatever [tabId] plays and takes the notification away if it was for that tab. */
    fun stopTab(tabId: String) {
        pausePlayers(tabId)
        stoppedTab = tabId
        stoppedAt = SystemClock.uptimeMillis()
        forgetTab(tabId)
    }

    /** The tab's title or URL may be another one. */
    fun onTabUpdated(tabId: String) {
        if (tabId == tracker.currentTab) schedulePublish()
    }

    fun onSettingsChanged() {
        if (!isEnabled()) endSession()
    }

    /** Puts the notification and the buttons into the app's new language (#90). */
    fun onLanguageChanged() {
        MediaPlaybackService.refreshChannelName(context)
        if (published == null) return
        published = null
        sessionState = null
        publish()
    }

    fun close() {
        endSession()
        handler.removeCallbacksAndMessages(null)
    }

    /** Without the notification a tab in the background has to stop; one on the screen may go on. */
    private fun endSession() {
        while (true) {
            val tabId = tracker.currentTab ?: return
            if (host.isTabShown(tabId)) forgetTab(tabId) else stopTab(tabId)
        }
    }

    // --- Controls -----------------------------------------------------------------------------

    fun onAction(action: MediaAction) {
        when (action) {
            MediaAction.PLAY -> sendToPlayer(MediaPageScript.PLAY)
            MediaAction.PAUSE -> sendToPlayer(MediaPageScript.PAUSE)
            MediaAction.REWIND -> sendToPlayer(MediaPageScript.skip(-MediaPageScript.SKIP_SECONDS))
            MediaAction.FORWARD -> sendToPlayer(MediaPageScript.skip(MediaPageScript.SKIP_SECONDS))
            MediaAction.STOP -> stop()
        }
    }

    fun stop() {
        tracker.currentTab?.let { stopTab(it) }
    }

    /** The system refused the service, or ended it. */
    fun onServiceLost() = endSession()

    private fun sendToPlayer(command: String) {
        tracker.currentKey?.let { send(it, command) }
    }

    private fun pausePlayers(tabId: String) {
        tracker.framesOf(tabId).forEach { send(it, MediaPageScript.PAUSE) }
        untracked.framesOf(tabId)
            .forEach { send(MediaTracker.FrameKey(tabId, it), MediaPageScript.PAUSE) }
    }

    private fun send(key: MediaTracker.FrameKey, command: String) {
        // The frame may be gone.
        runCatching { (key.frame as JavaScriptReplyProxy).postMessage(command) }
    }

    private inner class SessionCallback : MediaSession.Callback() {
        override fun onPlay() = onAction(MediaAction.PLAY)
        override fun onPause() = onAction(MediaAction.PAUSE)
        override fun onStop() = onAction(MediaAction.STOP)
        override fun onRewind() = onAction(MediaAction.REWIND)
        override fun onFastForward() = onAction(MediaAction.FORWARD)
        override fun onSeekTo(pos: Long) {
            val duration = tracker.current?.report?.durationMs ?: return
            sendToPlayer(MediaPageScript.seekTo(pos.coerceIn(0, duration)))
        }
        override fun onCustomAction(action: String, extras: Bundle?) {
            MediaAction.of(action)?.let { onAction(it) }
        }
    }

    // --- Notification and session -------------------------------------------------------------

    private fun update(change: (now: Long) -> Unit) {
        val previous = tracker.currentTab
        change(SystemClock.uptimeMillis())
        val current = tracker.currentTab
        if (previous != current) {
            if (previous != null && !host.isTabShown(previous)) {
                // Overtaken by another tab while in the background.
                pausePlayers(previous)
                tracker.dropTab(previous, SystemClock.uptimeMillis())
            }
            host.onMediaTabChanged(previous, current)
        }
        handler.removeCallbacks(expireRunnable)
        tracker.expiresAt()?.let { handler.postAtTime(expireRunnable, it) }
        if (current == null) release() else schedulePublish()
    }

    /** Spaced out, as a page can report as often as it likes. */
    private fun schedulePublish() {
        if (handler.hasCallbacks(publishRunnable)) return
        handler.postAtTime(publishRunnable, lastPublishAt + PUBLISH_INTERVAL_MS)
    }

    private fun publish() {
        val entry = tracker.current ?: return
        val tab = tracker.currentTab?.let { host.tab(it) } ?: return
        lastPublishAt = SystemClock.uptimeMillis()
        val label = MediaLabel.of(tab, texts.getString(R.string.media_private_title))
        val report = entry.report
        val before = published
        val session = session ?: createSession().also { session = it }
        val now = Published(label, report, entry.reportedAt)
        published = now

        if (before == null || before.label != label || before.report.durationMs != report.durationMs) {
            session.setMetadata(buildMetadata(label, report))
        }
        if (!continues(sessionState, now)) {
            sessionState = now
            session.setPlaybackState(buildPlaybackState(entry))
        }
        if (before == null || before.label != label || before.report.isPlaying != report.isPlaying ||
            (before.report.durationMs == null) != (report.durationMs == null)
        ) {
            MediaPlaybackService.show(context, this)
        }
    }

    /** Whether [now] is where the system expects to be, given [before]. */
    private fun continues(before: Published?, now: Published): Boolean {
        val old = before?.report ?: return false
        val played = if (old.isPlaying && !old.buffering) ((now.at - before.at) * old.rate).toLong() else 0
        return old.copy(positionMs = 0) == now.report.copy(positionMs = 0) &&
            abs(old.positionMs + played - now.report.positionMs) < POSITION_TOLERANCE_MS
    }

    private fun createSession(): MediaSession {
        ContextCompat.registerReceiver(
            context,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        return try {
            MediaSession(context, "tobira").apply {
                setCallback(SessionCallback(), handler)
                setPlaybackToLocal(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                setSessionActivity(openTabIntent())
                isActive = true
            }
        } catch (e: Throwable) {
            runCatching { context.unregisterReceiver(noisyReceiver) }
            throw e
        }
    }

    private fun release() {
        handler.removeCallbacks(publishRunnable)
        published = null
        sessionState = null
        val old = session ?: return
        session = null
        runCatching { context.unregisterReceiver(noisyReceiver) }
        old.isActive = false
        old.release()
        MediaPlaybackService.hide(context, this)
    }

    private fun buildMetadata(label: MediaLabel, report: MediaReport): MediaMetadata =
        MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, label.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, label.site)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, report.durationMs ?: -1)
            .build()

    /** Android 13+ takes the buttons from here, and older versions from the notification. */
    private fun buildPlaybackState(entry: MediaTracker.Entry): PlaybackState {
        val report = entry.report
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
        val builder = PlaybackState.Builder()
        if (report.durationMs != null) {
            actions = actions or PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD
            addCustomAction(builder, MediaAction.REWIND)
            addCustomAction(builder, MediaAction.FORWARD)
        }
        addCustomAction(builder, MediaAction.STOP)
        val state = when {
            !report.isPlaying -> PlaybackState.STATE_PAUSED
            report.buffering -> PlaybackState.STATE_BUFFERING
            else -> PlaybackState.STATE_PLAYING
        }
        val age = SystemClock.uptimeMillis() - entry.reportedAt
        return builder
            .setActions(actions)
            .setState(
                state,
                report.positionMs,
                if (state == PlaybackState.STATE_PLAYING) report.rate else 0f,
                SystemClock.elapsedRealtime() - age,
            )
            .build()
    }

    private fun addCustomAction(builder: PlaybackState.Builder, action: MediaAction) {
        builder.addCustomAction(action.id, texts.getString(action.label), action.icon)
    }

    /** Null when nothing is played any more. */
    fun buildNotification(): Notification? {
        val session = session ?: return null
        val shown = published ?: return null
        val seekable = shown.report.durationMs != null
        val buttons = listOfNotNull(
            MediaAction.REWIND.takeIf { seekable },
            if (shown.report.isPlaying) MediaAction.PAUSE else MediaAction.PLAY,
            MediaAction.FORWARD.takeIf { seekable },
            MediaAction.STOP,
        )
        val compact = IntArray(if (seekable) 3 else 1) { it }
        val builder = Notification.Builder(context, MediaPlaybackService.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_media_play)
            .setContentTitle(shown.label.title)
            .setContentText(shown.label.site)
            .setContentIntent(openTabIntent())
            .setDeleteIntent(actionIntent(MediaAction.STOP))
            // The lock screen shows it in full; the label holds back what is private.
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOngoing(shown.report.isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(*compact),
            )
        for (action in buttons) {
            val icon = Icon.createWithResource(context, action.icon)
            builder.addAction(
                Notification.Action.Builder(icon, texts.getString(action.label), actionIntent(action)).build(),
            )
        }
        return builder.build()
    }

    private fun actionIntent(action: MediaAction): PendingIntent = PendingIntent.getService(
        context,
        0,
        Intent(context, MediaPlaybackService::class.java).setAction(action.id),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openTabIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_SHOW_MEDIA_TAB)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val PUBLISH_INTERVAL_MS = 200L
        const val POSITION_TOLERANCE_MS = 1_000L
        const val STOP_SETTLE_MS = 1_000L
    }
}
