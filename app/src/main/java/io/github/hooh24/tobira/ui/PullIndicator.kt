package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.theme.themeColor

/** The arrow that comes down from the top of a page while it is pulled (#166), in [host]. */
class PullIndicator(private val host: FrameLayout) {
    private val density = host.resources.displayMetrics.density
    private val size = (SIZE_DP * density).toInt()
    private var view: ImageView? = null
    private var ready = false

    /** [pulled] as from [PullGesture.onMove]; [page] is the page being pulled. */
    fun show(page: View, pulled: Float) {
        val icon = view ?: createView(page).also {
            view = it
            host.addView(it)
        }
        // Slower and slower past the point that is enough.
        val way = if (pulled <= 1f) pulled else 1f + (1f - 1f / pulled) * OVER_PULL
        icon.translationY = topOf(page) - size + way * (size + REST_DP * density)
        icon.rotation = way * 270f
        icon.alpha = (pulled * 2f).coerceAtMost(1f)
        val isReady = pulled >= 1f
        if (isReady == ready) return
        ready = isReady
        icon.imageTintList = tint(icon)
        if (isReady) icon.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** With [reloading] it turns on its way out; the progress bar shows the rest. */
    fun hide(reloading: Boolean = false) {
        val icon = view ?: return
        view = null
        ready = false
        icon.animate()
            .alpha(0f)
            .rotationBy(if (reloading) 360f else 0f)
            .scaleX(0.6f)
            .scaleY(0.6f)
            .setDuration(if (reloading) RELOAD_MS else CANCEL_MS)
            .withEndAction { host.removeView(icon) }
            .start()
    }

    @SuppressLint("RtlHardcoded")
    private fun createView(page: View) = ImageView(host.context).apply {
        setImageResource(R.drawable.ic_refresh)
        val padding = (9 * density).toInt()
        setPadding(padding, padding, padding, padding)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.themeColor(R.attr.themeBarElevated))
            setStroke(density.toInt().coerceAtLeast(1), context.getColor(R.color.border_input))
        }
        imageTintList = tint(this)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.LEFT).apply {
            // In a split it belongs to one of the pages.
            leftMargin = leftOf(page) + (page.width - size) / 2
        }
    }

    private fun tint(icon: View): ColorStateList = ColorStateList.valueOf(
        if (ready) icon.context.themeColor(R.attr.themeAccent) else icon.context.getColor(R.color.text_secondary),
    )

    private fun leftOf(page: View): Int = place(page)[0] - place(host)[0]

    private fun topOf(page: View): Float = (place(page)[1] - place(host)[1]).toFloat()

    private fun place(view: View) = IntArray(2).also { view.getLocationInWindow(it) }

    private companion object {
        const val SIZE_DP = 40f
        /** Below the top of the page once it is pulled far enough. */
        const val REST_DP = 20f
        const val OVER_PULL = 0.5f
        const val RELOAD_MS = 450L
        const val CANCEL_MS = 150L
    }
}
