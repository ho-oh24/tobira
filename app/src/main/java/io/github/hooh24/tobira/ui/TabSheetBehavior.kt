package io.github.hooh24.tobira.ui

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetBehavior
import io.github.hooh24.tobira.R
import kotlin.math.abs

/**
 * Leaves swipes on the tab cards to them (#103): sideways they scroll, up and down they close a tab.
 * Next to the cards only sideways ones are; the sheet looks at nothing but the vertical distance, so
 * it would take over any quick flick that is slightly slanted.
 */
class TabSheetBehavior(context: Context, attrs: AttributeSet?) : BottomSheetBehavior<View>(context, attrs) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f

    /** The gesture began on the cards and its direction is not known yet. */
    private var undecided = false
    private var sideways = false
    private var onCard = false
    private val stripBounds = Rect()

    override fun onInterceptTouchEvent(parent: CoordinatorLayout, child: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val strip = child.findViewById<TabStripRecyclerView>(R.id.tabStripRecycler)
                downX = event.x
                downY = event.y
                sideways = false
                undecided = strip != null && strip.isVisible &&
                    parent.isPointInChildBounds(strip, event.x.toInt(), event.y.toInt())
                onCard = undecided && strip != null && run {
                    stripBounds.set(0, 0, strip.width, strip.height)
                    parent.offsetDescendantRectToMyCoords(strip, stripBounds)
                    strip.hasCardAt(event.x - stripBounds.left, event.y - stripBounds.top)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (undecided) {
                    val dx = abs(event.x - downX)
                    val dy = abs(event.y - downY)
                    if (dx > touchSlop || dy > touchSlop) {
                        undecided = false
                        sideways = dx > dy
                    }
                }
                if (sideways || onCard) return false
            }
        }
        return super.onInterceptTouchEvent(parent, child, event)
    }
}
