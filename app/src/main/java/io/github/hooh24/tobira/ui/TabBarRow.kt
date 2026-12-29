package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import androidx.core.view.updateLayoutParams
import io.github.hooh24.tobira.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The tab bar with its + button. Below the page, swiping up anywhere on it opens the tab list
 * (#114). Everything else is left to the tabs: sideways they scroll, a swipe down closes one and a
 * long press moves it. A tab held by a long press can also be carried out of the bar, up onto the
 * page (#100). In another [position] these directions differ (#107).
 */
class TabBarRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** Turns the row into a column at the sides (#102). [BarPlacement] puts it in its place. */
    var position = TabBarPosition.DEFAULT
        set(value) {
            field = value
            arrange()
        }

    /** In dp, above or below the page; beside it the bar gets wider or narrower instead (#162). */
    var barHeight = BarHeight.TAB_BAR.default
        set(value) {
            if (field == value) return
            field = value
            arrange()
        }

    var onSwipeToPage: () -> Unit = {}

    /** Id of the tab being held and moved within the bar, if any. */
    var heldTab: () -> String? = { null }

    /** That tab left the bar; from here on the bar's tabs no longer see the finger. */
    var onCarryStart: (tabId: String) -> Unit = {}

    /** Positions are on the screen. */
    var onCarryMove: (rawX: Float, rawY: Float) -> Unit = { _, _ -> }
    var onCarryEnd: (tabId: String, rawX: Float, rawY: Float) -> Unit = { _, _, _ -> }
    var onCarryCancel: () -> Unit = {}

    /**
     * A tab was held and let go without moving it. The position is on the screen. Returning true
     * keeps that from counting as a tap on the tab too.
     */
    var onHeldTabReleased: (tabId: String, rawX: Float, rawY: Float) -> Boolean = { _, _, _ -> false }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downRawX = 0f
    private var downRawY = 0f
    private var moved = false

    private var carriedTab: String? = null
    private val carryDistance: Float
        get() = (if (position.isSide) SIDE_CARRY_DP else CARRY_DP) * resources.displayMetrics.density

    private val threshold = SWIPE_DP * resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f

    private val linePaint = Paint().apply { color = context.getColor(R.color.border_subtle) }

    /** Light and dark changed (#148). */
    fun refreshColors() {
        linePaint.color = context.getColor(R.color.border_subtle)
        invalidate()
    }

    private val lineSize = resources.getDimensionPixelSize(R.dimen.tab_bar_line)

    private fun arrange() {
        val side = position.isSide
        orientation = if (side) VERTICAL else HORIZONTAL
        val match = LayoutParams.MATCH_PARENT
        val thickness = if (side) {
            BarHeight.sideWidth(resources.getDimensionPixelSize(R.dimen.tab_bar_side_width), barHeight)
        } else {
            (barHeight * resources.displayMetrics.density).roundToInt()
        }
        // Below the page the bar has no line of its own.
        val line = if (position == TabBarPosition.BOTTOM) 0 else lineSize
        layoutParams = if (side) LayoutParams(thickness + line, match) else LayoutParams(match, thickness + line)
        setPadding(
            if (position == TabBarPosition.RIGHT) line else 0,
            0,
            if (position == TabBarPosition.LEFT) line else 0,
            if (position == TabBarPosition.TOP) line else 0,
        )
        fun resize(id: Int, length: Int, share: Float = 0f) =
            findViewById<View>(id).updateLayoutParams<LayoutParams> {
                width = if (side) match else length
                height = if (side) length else match
                weight = share
            }
        resize(R.id.tabBarRecycler, length = 0, share = 1f)
        resize(R.id.tabBarNewTabLine, length = lineSize)
        resize(
            R.id.btnNewTab,
            length = resources.getDimensionPixelSize(if (side) R.dimen.tab_bar_side_tab_height else R.dimen.tab_bar_new_tab_width),
        )
    }

    /** The line between the bar and the page. */
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        when (position) {
            TabBarPosition.TOP -> canvas.drawRect(0f, h - lineSize, w, h, linePaint)
            TabBarPosition.LEFT -> canvas.drawRect(w - lineSize, 0f, w, h, linePaint)
            TabBarPosition.RIGHT -> canvas.drawRect(0f, 0f, lineSize.toFloat(), h, linePaint)
            TabBarPosition.BOTTOM, TabBarPosition.HIDDEN -> Unit
        }
    }

    /** Here rather than in [onInterceptTouchEvent], which a tab being moved turns off. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val carried = carriedTab
        if (carried != null) {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> onCarryMove(event.rawX, event.rawY)
                MotionEvent.ACTION_UP -> {
                    carriedTab = null
                    onCarryEnd(carried, event.rawX, event.rawY)
                }
                MotionEvent.ACTION_CANCEL -> {
                    carriedTab = null
                    onCarryCancel()
                }
            }
            return true
        }
        if (event.actionMasked == MotionEvent.ACTION_MOVE &&
            position.isOverPage(event.x, event.y, width, height, carryDistance)
        ) {
            heldTab()?.let { tabId ->
                carriedTab = tabId
                onCarryStart(tabId)
                // Puts the tab back in its place in the bar.
                cancelInBar(event)
                onCarryMove(event.rawX, event.rawY)
                return true
            }
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                moved = false
            }

            MotionEvent.ACTION_MOVE ->
                if (hypot(event.rawX - downRawX, event.rawY - downRawY) > touchSlop) moved = true

            MotionEvent.ACTION_UP -> {
                val held = if (moved) null else heldTab()
                if (held != null && onHeldTabReleased(held, event.rawX, event.rawY)) {
                    cancelInBar(event)
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun cancelInBar(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    /** Not called once the tabs have claimed the gesture by scrolling or by dragging one. */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
            }

            MotionEvent.ACTION_MOVE -> if (position.isSwipeToPage(event.x - downX, event.y - downY, threshold)) {
                onSwipeToPage()
                // The rest of the gesture is nobody's.
                return true
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility") // The tab list also has its button.
    override fun onTouchEvent(event: MotionEvent): Boolean = true

    companion object {
        internal const val SWIPE_DP = 16f

        /** How far above or below the bar a held tab leaves it; closer, it is still being moved sideways. */
        private const val CARRY_DP = 32f

        /** The same beside it. It is wide, so the finger has come a long way by then. */
        private const val SIDE_CARRY_DP = 8f

        /** How much more up than sideways it has to be. */
        private const val VERTICAL_BIAS = 1.2f

        internal fun isSwipeUp(dx: Float, dy: Float, threshold: Float): Boolean =
            -dy > threshold && -dy > abs(dx) * VERTICAL_BIAS
    }
}
