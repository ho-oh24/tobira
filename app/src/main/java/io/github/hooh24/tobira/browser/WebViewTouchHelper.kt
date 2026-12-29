package io.github.hooh24.tobira.browser

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.webkit.WebView
import kotlin.math.hypot

/** The finger that long-pressed something, while it is still down (#44). Screen coordinates. */
class HeldTouch(val startRawX: Float, val startRawY: Float) {

    interface Listener {
        fun onMove(rawX: Float, rawY: Float)
        fun onRelease(rawX: Float, rawY: Float)
        fun onCancel()
    }

    var isFinished = false
        private set
    private var listener: Listener? = null

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    companion object {
        /** A long press that has already ended. */
        fun released(rawX: Float, rawY: Float) = HeldTouch(rawX, rawY).apply { isFinished = true }
    }

    internal fun dispatch(event: MotionEvent) {
        if (isFinished) return
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> listener?.onMove(event.rawX, event.rawY)
            MotionEvent.ACTION_UP -> finish { it.onRelease(event.rawX, event.rawY) }
            // The finger that opened the menu is index 0 until it is lifted.
            MotionEvent.ACTION_POINTER_UP ->
                if (event.actionIndex == 0) finish { it.onRelease(event.rawX, event.rawY) }
            MotionEvent.ACTION_CANCEL -> finish { it.onCancel() }
        }
    }

    private fun finish(notify: (Listener) -> Unit) {
        isFinished = true
        listener?.let(notify)
    }
}

/**
 * Watches the touches of one WebView for the long-press menus.
 *
 * - Chromium drops every tap event, long press included, of a touch that stops a fling, so
 *   holding a link right after flinging did nothing (#42). When such a touch stays still, it is
 *   cancelled and started again: the new touch is an ordinary one and gets its long press, with
 *   hit test data taken after the page stopped. A still release is turned into a cancel, so
 *   stopping a scroll never opens a link.
 * - [watcher] learns of the touches and of the page's scrolling for hiding the bars (#138), as a
 *   WebView has only one listener for each.
 * - [capture] takes the rest of the gesture away from the page for the pie menu (#44).
 */
class WebViewTouchHelper(private val webView: WebView, private val watcher: Watcher? = null) {

    interface Watcher {
        /** Before the page sees it. Not while a menu has the finger, except for how that ends. */
        fun onTouch(event: MotionEvent)
        fun onScrolled(scrollY: Int)
    }


    private val touchSlop = ViewConfiguration.get(webView.context).scaledTouchSlop.toFloat()
    private val minFlingVelocity = ViewConfiguration.get(webView.context).scaledMinimumFlingVelocity.toFloat()

    private var velocityTracker: VelocityTracker? = null
    private var pointerDown = false
    private var downAt = 0L
    private var downX = 0f
    private var downY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var moved = false

    private var lastRootScrollAt = 0L
    /** When the previous gesture ended as a fling; 0 if it did not. */
    private var flingReleasedAt = 0L
    private var flingScrolledRoot = false

    /** Latest event of a touch that is waiting to be restarted. */
    private var pendingEvent: MotionEvent? = null
    private var restarted = false
    private var longPressSeen = false
    private var heldTouch: HeldTouch? = null

    private val restartRunnable = Runnable { restartTouch() }

    @SuppressLint("ClickableViewAccessibility")
    fun attach() {
        webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            lastRootScrollAt = SystemClock.uptimeMillis()
            watcher?.onScrolled(scrollY)
        }
        webView.setOnTouchListener { _, event -> onTouch(event) }
    }

    /** Call when WebView reports a long press, whatever was hit. */
    fun onLongPress() {
        longPressSeen = true
        clearPendingRestart()
    }

    /**
     * Keeps the rest of the current gesture from the page and hands it to the returned object.
     * Null when no finger is down (long click from a keyboard or an accessibility service).
     */
    fun capture(): HeldTouch? {
        heldTouch?.let { return it }
        if (!pointerDown) return null
        val touch = HeldTouch(lastRawX, lastRawY)
        heldTouch = touch
        // Not from inside WebView's own long press callback: it is still handling the gesture.
        webView.post { if (webView.isAttachedToWindow) sendCancelToPage() }
        return touch
    }

    /** Returns true when the event must not reach the page. */
    private fun onTouch(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            watcher?.onTouch(event)
            onDown(event)
            return false
        }
        val ended = event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        if (ended) pointerDown = false
        if (ended || heldTouch == null) watcher?.onTouch(event)

        heldTouch?.let { touch ->
            touch.dispatch(event)
            if (ended) {
                heldTouch = null
                endTracking()
            }
            return true
        }

        lastRawX = event.rawX
        lastRawY = event.rawY
        velocityTracker?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                // A restarted touch only ends as a real UP when it clearly became a scroll.
                val slop = if (restarted) touchSlop * RESTARTED_SLOP_FACTOR else touchSlop
                if (hypot(event.x - downX, event.y - downY) > slop) {
                    moved = true
                    clearPendingRestart()
                } else if (pendingEvent != null) {
                    keepPendingEvent(event)
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                moved = true
                clearPendingRestart()
            }

            MotionEvent.ACTION_UP -> {
                clearPendingRestart()
                if (restarted && !moved && !longPressSeen) {
                    sendCancelToPage()
                    endTracking()
                    return true
                }
                recordFling()
                endTracking()
            }

            MotionEvent.ACTION_CANCEL -> {
                clearPendingRestart()
                endTracking()
            }
        }
        return false
    }

    private fun onDown(event: MotionEvent) {
        clearPendingRestart()
        endTracking()
        val now = SystemClock.uptimeMillis()
        val restartDelay = restartDelayMs(now, lastRootScrollAt, flingReleasedAt, flingScrolledRoot)
        flingReleasedAt = 0L

        heldTouch = null
        pointerDown = true
        downAt = now
        downX = event.x
        downY = event.y
        lastRawX = event.rawX
        lastRawY = event.rawY
        moved = false
        restarted = false
        longPressSeen = false
        velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }

        if (restartDelay != null) {
            keepPendingEvent(event)
            webView.postDelayed(restartRunnable, restartDelay)
        }
    }

    private fun recordFling() {
        val tracker = velocityTracker ?: return
        if (!moved || longPressSeen) return
        tracker.computeCurrentVelocity(1000)
        if (hypot(tracker.xVelocity, tracker.yVelocity) < minFlingVelocity) return
        flingReleasedAt = SystemClock.uptimeMillis()
        flingScrolledRoot = lastRootScrollAt >= downAt
    }

    private fun endTracking() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun keepPendingEvent(event: MotionEvent) {
        pendingEvent?.recycle()
        pendingEvent = MotionEvent.obtain(event)
    }

    private fun clearPendingRestart() {
        webView.removeCallbacks(restartRunnable)
        pendingEvent?.recycle()
        pendingEvent = null
    }

    private fun restartTouch() {
        val last = pendingEvent ?: return
        pendingEvent = null
        if (pointerDown && webView.isAttachedToWindow) {
            sendCancelToPage()
            restarted = true
            downX = last.x
            downY = last.y
            val down = downEventAt(last)
            webView.onTouchEvent(down)
            down.recycle()
        }
        last.recycle()
    }

    private fun sendCancelToPage() {
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, downX, downY, 0)
        webView.onTouchEvent(cancel)
        cancel.recycle()
    }

    /** A new touch at [source]'s position, keeping its device, tool and screen offset. */
    private fun downEventAt(source: MotionEvent): MotionEvent {
        val now = SystemClock.uptimeMillis()
        val properties = MotionEvent.PointerProperties().also { source.getPointerProperties(0, it) }
        val coords = MotionEvent.PointerCoords().also {
            source.getPointerCoords(0, it)
            it.x = source.rawX
            it.y = source.rawY
        }
        return MotionEvent.obtain(
            now, now, MotionEvent.ACTION_DOWN, 1, arrayOf(properties), arrayOf(coords),
            source.metaState, source.buttonState, source.xPrecision, source.yPrecision,
            source.deviceId, source.edgeFlags, source.source, source.flags,
        ).apply { offsetLocation(source.x - source.rawX, source.y - source.rawY) }
    }

    companion object {
        private const val RESTARTED_SLOP_FACTOR = 1.5f

        /** Longer than a normal tap, so a quick tap is never restarted. */
        internal const val RESTART_DELAY_MS = 150L
        internal const val RESTART_DELAY_UNSURE_MS = 250L

        /** Scroll callbacks come every frame during a fling; leave room for slow frames. */
        private const val ROOT_SCROLL_ACTIVE_MS = 150L
        private const val INNER_FLING_MAX_MS = 2_000L

        /**
         * How long a touch that starts at [now] must stay still before it is restarted, or null
         * when it did not interrupt a fling. Only the page's own scrolling is reported to the app;
         * after a fling that did not move the page (an inner scroll area) it is a guess, so the
         * wait is longer.
         */
        internal fun restartDelayMs(
            now: Long,
            lastRootScrollAt: Long,
            flingReleasedAt: Long,
            flingScrolledRoot: Boolean,
        ): Long? = when {
            flingReleasedAt == 0L -> null
            now - lastRootScrollAt <= ROOT_SCROLL_ACTIVE_MS -> RESTART_DELAY_MS
            !flingScrolledRoot && now - flingReleasedAt <= INNER_FLING_MAX_MS -> RESTART_DELAY_UNSURE_MS
            else -> null
        }
    }
}
