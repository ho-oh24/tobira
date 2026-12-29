package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import io.github.hooh24.tobira.R
import kotlin.math.abs

/** Says how far double taps skipped a video (#165), right above the finger, in [root]. */
class SkipBubble(private val root: FrameLayout) {
    private var view: TextView? = null
    private var touchX = 0f
    private var touchY = 0f
    private val hideRunnable = Runnable { hide() }

    /** Where the last finger came down, on the screen. */
    fun onTouch(rawX: Float, rawY: Float) {
        touchX = rawX
        touchY = rawY
    }

    @SuppressLint("RtlHardcoded")
    fun show(seconds: Int) {
        val density = root.resources.displayMetrics.density
        val bubble = view ?: TextView(root.context).apply {
            setBackgroundResource(R.drawable.bg_skip_bubble)
            setTextColor(context.getColor(R.color.text_on_picture))
            textSize = 15f
            val side = (16 * density).toInt()
            val top = (10 * density).toInt()
            setPadding(side, top, side, top)
            elevation = 12 * density
            outlineProvider = null
        }.also {
            view = it
            root.addView(
                it,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.LEFT,
                ),
            )
        }
        bubble.text = root.context.getString(
            if (seconds < 0) R.string.video_skipped_back else R.string.video_skipped_forward,
            abs(seconds),
        )
        bubble.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val location = IntArray(2).also { root.getLocationOnScreen(it) }
        val maxX = (root.width - bubble.measuredWidth).coerceAtLeast(0).toFloat()
        val maxY = (root.height - bubble.measuredHeight).coerceAtLeast(0).toFloat()
        bubble.translationX = (touchX - location[0] - bubble.measuredWidth / 2f).coerceIn(0f, maxX)
        bubble.translationY =
            (touchY - location[1] - bubble.measuredHeight - ABOVE_FINGER_DP * density).coerceIn(0f, maxY)
        root.removeCallbacks(hideRunnable)
        root.postDelayed(hideRunnable, SHOWN_MS)
    }

    fun hide() {
        root.removeCallbacks(hideRunnable)
        view?.let { root.removeView(it) }
        view = null
    }

    private companion object {
        const val SHOWN_MS = 700L
        const val ABOVE_FINGER_DP = 40f
    }
}
