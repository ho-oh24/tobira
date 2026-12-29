package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * Overlay banner that can be swiped away sideways (#45). It owns its whole show / drag / hide
 * animation, so a fade, the auto-dismiss timer and a drag never leave it half moved or half faded.
 */
class SwipeDismissLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** The user swiped it away; runs at once, while the banner is still sliding out. */
    var onSwipeDismiss: (() -> Unit)? = null

    /** A drag began (pause the auto-dismiss timer). */
    var onDragStart: (() -> Unit)? = null

    /** A drag ended without dismissing (restart the timer). */
    var onDragCancel: (() -> Unit)? = null

    /** The banner is gone from the screen, whatever closed it. */
    var onHidden: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val flingVelocityPx = FLING_VELOCITY_DP * resources.displayMetrics.density

    private var velocityTracker: VelocityTracker? = null
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragStartRawX = 0f

    /** The current gesture may still become (or already is) a drag. */
    private var tracking = false
    private var dragging = false
    private var hiding = false

    fun show() {
        animate().cancel()
        stopTracking()
        if (visibility != View.VISIBLE || hiding) {
            hiding = false
            translationX = 0f
            alpha = 0f
            visibility = View.VISIBLE
        }
        animate().translationX(0f).alpha(1f).setDuration(SHOW_MS).start()
    }

    /** Fades out, or disappears at once without [animated]. Returns false if it was not showing. */
    fun hide(animated: Boolean = true): Boolean {
        if (visibility != View.VISIBLE || hiding) return false
        startHiding()
        if (animated) {
            animate().alpha(0f).setDuration(HIDE_MS).withEndAction { finishHiding() }.start()
        } else {
            finishHiding()
        }
        return true
    }

    private fun startHiding() {
        hiding = true
        stopTracking()
        animate().cancel()
    }

    private fun finishHiding() {
        hiding = false
        visibility = View.GONE
        translationX = 0f
        alpha = 1f
        onHidden?.invoke()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            stopTracking()
            if (!hiding) {
                tracking = true
                downRawX = event.rawX
                downRawY = event.rawY
                velocityTracker = VelocityTracker.obtain()
            }
        }
        velocityTracker?.let { tracker ->
            // Screen coordinates: local ones shift as the banner follows the finger.
            val copy = MotionEvent.obtain(event)
            copy.setLocation(event.rawX, event.rawY)
            tracker.addMovement(copy)
            copy.recycle()
        }
        return super.dispatchTouchEvent(event)
    }

    /** Takes the gesture over from the buttons once it is a sideways drag; taps stay theirs. */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (hiding) return true
        if (event.actionMasked == MotionEvent.ACTION_MOVE) maybeStartDrag(event)
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility") // Dismissing is also on the close button.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                maybeStartDrag(event)
                if (dragging) {
                    translationX = event.rawX - dragStartRawX
                    alpha = 1f - DRAG_FADE * (abs(translationX) / width.coerceAtLeast(1)).coerceAtMost(1f)
                }
            }

            MotionEvent.ACTION_UP -> if (dragging) endDrag() else stopTracking()
            // The finger being followed left while another stays down.
            MotionEvent.ACTION_POINTER_UP -> if (dragging && event.actionIndex == 0) cancelDrag()
            MotionEvent.ACTION_CANCEL -> if (dragging) cancelDrag() else stopTracking()
        }
        return true
    }

    private fun maybeStartDrag(event: MotionEvent) {
        if (!tracking || dragging) return
        val dx = event.rawX - downRawX
        if (abs(dx) <= touchSlop || abs(dx) <= abs(event.rawY - downRawY)) return
        dragging = true
        animate().cancel()
        // May still be settling back from the previous drag.
        dragStartRawX = event.rawX - translationX
        parent?.requestDisallowInterceptTouchEvent(true)
        onDragStart?.invoke()
    }

    private fun endDrag() {
        val velocityX = velocityTracker?.run {
            computeCurrentVelocity(1000)
            xVelocity
        } ?: 0f
        if (!shouldDismiss(translationX, velocityX, width, flingVelocityPx)) {
            cancelDrag()
            return
        }
        val outside = if (translationX > 0f) width + right else -(width + right)
        startHiding()
        animate().translationX(outside.toFloat()).alpha(0f).setDuration(SWIPE_OUT_MS)
            .withEndAction { finishHiding() }
            .start()
        onSwipeDismiss?.invoke()
    }

    private fun cancelDrag() {
        stopTracking()
        animate().translationX(0f).alpha(1f).setDuration(SETTLE_MS).start()
        onDragCancel?.invoke()
    }

    override fun onDetachedFromWindow() {
        animate().cancel()
        stopTracking()
        super.onDetachedFromWindow()
    }

    private fun stopTracking() {
        tracking = false
        dragging = false
        velocityTracker?.recycle()
        velocityTracker = null
    }

    companion object {
        private const val SHOW_MS = 180L
        private const val HIDE_MS = 150L
        private const val SWIPE_OUT_MS = 150L
        private const val SETTLE_MS = 180L
        private const val DRAG_FADE = 0.6f
        private const val DISMISS_FRACTION = 0.35f
        private const val FLING_VELOCITY_DP = 500f

        /** Far enough, or flung the way it was dragged; a flick back always keeps the banner. */
        internal fun shouldDismiss(offset: Float, velocity: Float, width: Int, flingVelocity: Float): Boolean {
            if (offset == 0f) return false
            if (abs(velocity) >= flingVelocity) return (velocity > 0f) == (offset > 0f)
            return width > 0 && abs(offset) >= width * DISMISS_FRACTION
        }
    }
}
