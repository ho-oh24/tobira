package io.github.hooh24.tobira.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout

/**
 * Holds a page's fullscreen view, which then stands in for the WebView. While [keepsPlaying] says
 * so, it is not told that the window is hidden, as it would pause the video (#132).
 */
class FullscreenLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    var keepsPlaying: () -> Boolean = { false }

    /** Every touch on it, before the page gets it. */
    var onTouched: (MotionEvent) -> Unit = {}

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        onTouched(event)
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchWindowVisibilityChanged(visibility: Int) {
        if (visibility == View.VISIBLE || !keepsPlaying()) super.dispatchWindowVisibilityChanged(visibility)
    }
}
