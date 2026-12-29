package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.core.view.isGone
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.HeldTouch
import io.github.hooh24.tobira.theme.themeColor
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The page area, which two tabs can share (#100). It places the pages in their panes, moves the
 * divider between them, and shows where a tab dragged over it would go.
 */
class SplitPaneLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    /** The pane a visible child belongs to; null fills the whole area. */
    var sideOf: (View) -> PaneSide? = { null }

    /** A finger went down on the pane that is not the active one. The page still gets the touch. */
    var onPaneTouched: (PaneSide) -> Unit = {}

    /** The divider was let go at a new place. */
    var onRatioChanged: (Float) -> Unit = {}

    /** The divider was let go at an end, which closes the pane there. */
    var onPaneClosed: (PaneSide) -> Unit = {}

    /** The divider was long-pressed without moving it; the finger is still down. */
    var onDividerHeld: (HeldTouch) -> Unit = {}

    private var split: TabSplit? = null
    private var activeSide = PaneSide.FIRST

    /** A finger is on the divider. It moves only once the finger clearly did ([resizing]). */
    private var grabbed = false
    private var resizing = false

    /**
     * Where the divider is while it is moved. The pages only take their new sizes once it is let go:
     * laying them out for every step made their own fixed bars lag behind.
     */
    private var movingRatio: Float? = null
    private var downX = 0f
    private var downY = 0f
    private var downRawX = 0f
    private var downRawY = 0f

    /** The finger that long-pressed the divider; it no longer moves it. */
    private var heldTouch: HeldTouch? = null
    private val holdRunnable = Runnable { holdDivider() }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    /** From the finger to the middle of the divider, so that it does not jump. */
    private var grabOffset = 0f
    private var closing: PaneSide? = null

    private var drop: PaneDrop? = null
    private var carried: Bitmap? = null
    private var carriedX = 0f
    private var carriedY = 0f

    private val density = resources.displayMetrics.density
    private val dividerSize = (DIVIDER_DP * density).toInt()
    private val touchMargin = TOUCH_MARGIN_DP * density
    private val location = IntArray(2)

    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dropPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val carriedPaint = Paint().apply { alpha = CARRIED_ALPHA }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = OUTLINE_DP * density
    }

    init {
        refreshColors()
    }

    /** Takes the colors of the color theme in use (#106). */
    fun refreshColors() {
        emptyPaint.color = context.getColor(R.color.bg_canvas)
        handlePaint.color = context.getColor(R.color.text_muted)
        dimPaint.color = context.getColor(R.color.scrim_address_bar)
        dividerPaint.color = context.themeColor(R.attr.themeBarElevated)
        dropPaint.color = context.themeColor(R.attr.themeAccentSurface)
        outlinePaint.color = context.themeColor(R.attr.themeAccent)
        invalidate()
    }

    /** Shows the panes of [split], or a single page with null. */
    fun showSplit(split: TabSplit?, activeSide: PaneSide?) {
        if (split == null) endResize()
        if (split == this.split && (activeSide == null || activeSide == this.activeSide)) return
        this.split = split
        if (activeSide != null) this.activeSide = activeSide
        requestLayout()
        invalidate()
    }

    /** Shows where the tab pictured by [picture] would go from this point on the screen. */
    fun showDrop(rawX: Float, rawY: Float, picture: Bitmap?) {
        drop = dropAt(rawX, rawY)
        carried = picture
        invalidate()
    }

    fun hideDrop() {
        drop = null
        carried = null
        invalidate()
    }

    fun dropAt(rawX: Float, rawY: Float): PaneDrop? {
        getLocationOnScreen(location)
        carriedX = rawX - location[0]
        carriedY = rawY - location[1]
        return PaneGeometry.dropAt(carriedX, carriedY, width, height)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        for (child in children) {
            if (child.isGone) continue
            val bounds = boundsOf(child, width, height)
            child.measure(
                MeasureSpec.makeMeasureSpec(bounds.width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(bounds.height, MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        for (child in children) {
            if (child.isGone) continue
            val bounds = boundsOf(child, right - left, bottom - top)
            child.layout(bounds.left, bounds.top, bounds.right, bounds.bottom)
        }
    }

    private fun boundsOf(child: View, width: Int, height: Int): PaneBounds {
        val split = split
        val side = if (split != null) sideOf(child) else null
        if (split == null || side == null) return PaneBounds(0, 0, width, height)
        return paneOf(split, side, width, height)
    }

    private fun paneOf(split: TabSplit, side: PaneSide, width: Int = this.width, height: Int = this.height) =
        PaneGeometry.pane(width, height, split.stacked, split.ratio, dividerSize, side)

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        val split = split ?: return false
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return false
        val offset = dividerCenter(split) - along(split, event)
        if (abs(offset) <= dividerSize / 2f + touchMargin) return true
        val side = if (offset > 0) PaneSide.FIRST else PaneSide.SECOND
        if (side != activeSide) onPaneTouched(side)
        return false
    }

    @SuppressLint("ClickableViewAccessibility") // Only the divider's drag ends up here.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        heldTouch?.let { touch ->
            touch.dispatch(event)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                heldTouch = null
            }
            return true
        }
        val split = split ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Also comes here when no page took a touch elsewhere.
                if (abs(dividerCenter(split) - along(split, event)) > dividerSize / 2f + touchMargin) return false
                grabbed = true
                downX = event.x
                downY = event.y
                downRawX = event.rawX
                downRawY = event.rawY
                postDelayed(holdRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                parent.requestDisallowInterceptTouchEvent(true)
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                if (grabbed && !resizing && hypot(event.x - downX, event.y - downY) > touchSlop) {
                    removeCallbacks(holdRunnable)
                    resizing = true
                    // Starts from where it is instead of jumping by the slop.
                    grabOffset = dividerCenter(split) - along(split, event)
                }
                if (resizing) moveDivider(split, along(split, event) + grabOffset)
            }

            MotionEvent.ACTION_UP -> if (grabbed) {
                val closed = closing
                val ratio = movingRatio
                endResize()
                if (closed != null) {
                    onPaneClosed(closed)
                } else if (ratio != null && ratio != split.ratio) {
                    this.split = split.copy(ratio = ratio)
                    requestLayout()
                    onRatioChanged(ratio)
                }
            }

            MotionEvent.ACTION_CANCEL -> endResize()
        }
        return true
    }

    private fun holdDivider() {
        if (!grabbed || resizing || split == null) return
        endResize()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val touch = HeldTouch(downRawX, downRawY)
        heldTouch = touch
        onDividerHeld(touch)
    }

    private fun moveDivider(split: TabSplit, center: Float) {
        val length = if (split.stacked) height else width
        val room = length - dividerSize
        if (room <= 0) return
        val position = (center - dividerSize / 2f) / room
        closing = PaneGeometry.closedBy(position)
        movingRatio = position.coerceIn(PaneGeometry.MIN_RATIO, 1f - PaneGeometry.MIN_RATIO)
        invalidate()
    }

    private fun endResize() {
        removeCallbacks(holdRunnable)
        grabbed = false
        resizing = false
        movingRatio = null
        closing = null
        invalidate()
    }

    private fun along(split: TabSplit, event: MotionEvent): Float = if (split.stacked) event.y else event.x

    private fun dividerCenter(split: TabSplit): Float {
        val first = paneOf(split, PaneSide.FIRST)
        return (if (split.stacked) first.bottom else first.right) + dividerSize / 2f
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(holdRunnable)
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        split?.let { drawSplit(canvas, it) }
        drop?.let { drawDrop(canvas, it) }
    }

    private val mutedHandleColor = ContextCompat.getColor(context, R.color.text_muted)

    private fun drawSplit(canvas: Canvas, laidOut: TabSplit) {
        val split = movingRatio?.let { laidOut.copy(ratio = it) } ?: laidOut
        if (split.ratio != laidOut.ratio) drawGrownPart(canvas, laidOut, split)
        val first = paneOf(split, PaneSide.FIRST)
        val second = paneOf(split, PaneSide.SECOND)
        val handleLength = HANDLE_LENGTH_DP * density / 2
        val handleWidth = HANDLE_WIDTH_DP * density / 2
        handlePaint.color = if (grabbed) outlinePaint.color else mutedHandleColor
        val center = dividerCenter(split)
        if (split.stacked) {
            canvas.drawRect(0f, first.bottom.toFloat(), width.toFloat(), second.top.toFloat(), dividerPaint)
            val middle = width / 2f
            canvas.drawRoundRect(
                middle - handleLength, center - handleWidth, middle + handleLength, center + handleWidth,
                handleWidth, handleWidth, handlePaint,
            )
        } else {
            canvas.drawRect(first.right.toFloat(), 0f, second.left.toFloat(), height.toFloat(), dividerPaint)
            val middle = height / 2f
            canvas.drawRoundRect(
                center - handleWidth, middle - handleLength, center + handleWidth, middle + handleLength,
                handleWidth, handleWidth, handlePaint,
            )
        }
        // The address bar and the menu act on this one.
        drawOutline(canvas, paneOf(split, activeSide))
        closing?.let { side ->
            val pane = paneOf(split, side)
            canvas.drawRect(
                pane.left.toFloat(), pane.top.toFloat(), pane.right.toFloat(), pane.bottom.toFloat(), dimPaint,
            )
        }
    }

    /** What the growing pane gains is still covered by the other page, which keeps its size until later. */
    private fun drawGrownPart(canvas: Canvas, laidOut: TabSplit, split: TabSplit) {
        val grown = if (split.ratio > laidOut.ratio) PaneSide.FIRST else PaneSide.SECOND
        val old = paneOf(laidOut, grown)
        val new = paneOf(split, grown)
        val part = when {
            split.stacked && grown == PaneSide.FIRST -> new.copy(top = old.bottom)
            split.stacked -> new.copy(bottom = old.top)
            grown == PaneSide.FIRST -> new.copy(left = old.right)
            else -> new.copy(right = old.left)
        }
        canvas.drawRect(
            part.left.toFloat(), part.top.toFloat(), part.right.toFloat(), part.bottom.toFloat(), emptyPaint,
        )
    }

    private fun drawDrop(canvas: Canvas, drop: PaneDrop) {
        val pane = PaneGeometry.pane(width, height, drop.stacked, 0.5f, dividerSize, drop.side)
        canvas.drawRect(
            pane.left.toFloat(), pane.top.toFloat(), pane.right.toFloat(), pane.bottom.toFloat(), dropPaint,
        )
        drawOutline(canvas, pane)
        carried?.let {
            // Above the finger, which would hide it.
            val left = (carriedX - it.width / 2f).coerceIn(0f, (width - it.width).coerceAtLeast(0).toFloat())
            val top = (carriedY - it.height * CARRIED_LIFT).coerceAtLeast(0f)
            canvas.drawBitmap(it, left, top, carriedPaint)
        }
    }

    private fun drawOutline(canvas: Canvas, pane: PaneBounds) {
        val inset = outlinePaint.strokeWidth / 2
        canvas.drawRect(pane.left + inset, pane.top + inset, pane.right - inset, pane.bottom - inset, outlinePaint)
    }

    private companion object {
        const val DIVIDER_DP = 8f
        /** The divider can be grabbed this far beside it too. */
        const val TOUCH_MARGIN_DP = 8f
        const val HANDLE_LENGTH_DP = 36f
        const val HANDLE_WIDTH_DP = 4f
        const val OUTLINE_DP = 1.5f
        const val CARRIED_ALPHA = 230
        const val CARRIED_LIFT = 1.75f
    }
}
