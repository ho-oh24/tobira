package io.github.hooh24.tobira.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import io.github.hooh24.tobira.R

/**
 * Keeps the app running while a tab plays (#132) and holds the notification; the player itself is
 * in the tab's WebView, and everything is decided by [TabMediaController].
 *
 * It is started while the app is in front, as Android 12+ demands, and stays in the foreground
 * while paused: from Android 15 on, WebView gets no audio focus in the background without it.
 */
class MediaPlaybackService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = owner
        if (controller == null) {
            // A button of a notification that is just going away.
            stopSelf()
            return START_NOT_STICKY
        }
        if (running !== this) enterForeground(controller)
        MediaAction.of(intent?.action)?.let { controller.onAction(it) }
        return START_NOT_STICKY
    }

    private fun enterForeground(controller: TabMediaController) {
        val notification = controller.buildNotification()
        if (notification == null) {
            stopSelf()
            return
        }
        try {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            running = this
        } catch (e: IllegalStateException) {
            // The app went to the background in the meantime.
            Log.w(TAG, "foreground service refused", e)
            controller.onServiceLost()
            stopSelf()
        }
    }

    /** Swiped away from the recent apps. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        owner?.stop()
        stopSelf()
    }

    override fun onDestroy() {
        // Not if it was ended on purpose by hide().
        if (running === this) {
            running = null
            owner?.onServiceLost()
        }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "media_playback"
        private const val NOTIFICATION_ID = 132
        private const val TAG = "MediaPlaybackService"

        /** Whose player the notification is for. */
        private var owner: TabMediaController? = null
        /** The service, once it is in the foreground. */
        private var running: MediaPlaybackService? = null

        /** Shows the notification of [controller], or brings it up to date. */
        fun show(context: Context, controller: TabMediaController) {
            owner = controller
            val manager = context.getSystemService(NotificationManager::class.java)
            if (running != null) {
                controller.buildNotification()?.let { manager.notify(NOTIFICATION_ID, it) }
                return
            }
            manager.createNotificationChannel(channel(context))
            try {
                // Not startForegroundService(): the app is in front, and that one crashes the app
                // if playback ends before the service is up.
                context.startService(Intent(context, MediaPlaybackService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "service refused", e)
                controller.onServiceLost()
            }
        }

        private fun channel(context: Context) = NotificationChannel(
            CHANNEL_ID,
            context.applicationContext.getString(R.string.media_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply { setShowBadge(false) }

        /** Renames the channel, if there is one yet, after the language changed (#90). */
        fun refreshChannelName(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) != null) manager.createNotificationChannel(channel(context))
        }

        fun hide(context: Context, controller: TabMediaController) {
            if (owner !== controller) return
            owner = null
            running?.stopForeground(STOP_FOREGROUND_REMOVE)
            running = null
            context.stopService(Intent(context, MediaPlaybackService::class.java))
        }
    }
}
