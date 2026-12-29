package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.menu.PieItem
import io.github.hooh24.tobira.menu.PieMenuLayout
import io.github.hooh24.tobira.theme.themeColor
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A pie menu to rearrange (#121), looking like [PieMenu] away from the edges of the screen: items
 * are dragged around the ring and taken out with their ×, and the + in the middle puts them back.
 */
class PieMenuEditorView(context: Context, attrs: AttributeSet?) : ViewGroup(context, attrs) {

    /** The user changed the layout; it is to be saved. */
    var onChanged: (PieMenuLayout) -> Unit = {}
    var onAddClick: () -> Unit = {}

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var menu: PieMenuLayout? = null

    /** In the order of the menu's shown items. */
    private val itemViews = mutableListOf<ItemView>()
    private var ring = PieMenuEditorGeometry.Ring(0f, 0f)

    private var pressed: ItemView? = null
    private var dragged: ItemView? = null
    private var downX = 0f
    private var downY = 0f

    /** Where the dragged item was when the finger went down, from the centre of the ring. */
    private var startX = 0f
    private var startY = 0f

    private val addButton = ImageButton(context).apply {
        setImageResource(R.drawable.ic_add)
        imageTintList = ColorStateList.valueOf(context.getColor(R.color.text_primary))
        scaleType = ImageView.ScaleType.FIT_CENTER
        val padding = dp(ADD_PADDING_DP).roundToInt()
        setPadding(padding, padding, padding, padding)
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.themeColor(R.attr.themeBarElevated))
            setStroke(strokeWidth(), context.getColor(R.color.border_input))
        }
        background = RippleDrawable(ColorStateList.valueOf(context.getColor(R.color.state_ripple_neutral)), circle, null)
        stateListAnimator = null
        contentDescription = context.getString(R.string.cd_add)
        setOnClickListener { onAddClick() }
    }

    init {
        // The other fingers do nothing.
        isMotionEventSplittingEnabled = false
        clipChildren = false
        addView(addButton)
    }

    fun show(menu: PieMenuLayout) {
        endDrag()
        pressed = null
        itemViews.forEach { removeView(it) }
        itemViews.clear()
        this.menu = menu
        menu.shown.forEach { addItemView(menu, it) }
        updateRing()
        updateButtons()
        placeItems(animate = false)
    }

    fun add(item: PieItem) {
        val menu = menu ?: return
        endDrag()
        menu.add(item)
        val view = addItemView(menu, item)
        updateRing()
        updateButtons()
        placeItems(animate = true)
        // The new one grows in its place instead of coming from somewhere.
        place(view, itemViews.lastIndex, animate = false)
        view.scaleX = 0f
        view.scaleY = 0f
        view.animate().scaleX(1f).scaleY(1f).setDuration(MOVE_MS).start()
        onChanged(menu)
    }

    private fun remove(view: ItemView) {
        val menu = menu ?: return
        if (dragged != null || !menu.remove(view.item)) return
        pressed = null
        itemViews.remove(view)
        removeView(view)
        updateRing()
        updateButtons()
        placeItems(animate = true)
        onChanged(menu)
    }

    private fun addItemView(menu: PieMenuLayout, item: PieItem): ItemView {
        val view = ItemView(context, item, context.getString(item.shortLabel(menu.context)))
        itemViews.add(view)
        addView(view)
        return view
    }

    private fun updateButtons() {
        val menu = menu ?: return
        itemViews.forEach { it.removeButton.isVisible = menu.canRemove(it.item) }
        addButton.isEnabled = menu.removed.isNotEmpty()
        addButton.alpha = if (addButton.isEnabled) 1f else DISABLED_ALPHA
    }

    // --- Sizes and places ------------------------------------------------------------------------

    private fun updateRing(width: Int = this.width, height: Int = this.height) {
        ring = PieMenuEditorGeometry.ring(
            count = itemViews.size,
            available = min(width, height) / 2f - dp(EDGE_MARGIN_DP),
            maxItemRadius = dp(ITEM_RADIUS_DP),
            baseRingRadius = dp(RING_RADIUS_DP),
            centerRadius = dp(ADD_RADIUS_DP),
            gap = dp(GAP_DP),
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = getDefaultSize(suggestedMinimumWidth, widthMeasureSpec)
        val height = getDefaultSize(suggestedMinimumHeight, heightMeasureSpec)
        setMeasuredDimension(width, height)
        updateRing(width, height)
        val addSize = exactly(2 * dp(ADD_RADIUS_DP))
        addButton.measure(addSize, addSize)
        val itemSize = exactly(2 * itemExtent())
        itemViews.forEach { it.measure(itemSize, itemSize) }
    }

    /** Everything goes to the centre; the items are moved to their places from there. */
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val left = (r - l - child.measuredWidth) / 2
            val top = (b - t - child.measuredHeight) / 2
            child.layout(left, top, left + child.measuredWidth, top + child.measuredHeight)
        }
        // Otherwise only an item came or went, and the others may be on their way.
        if (changed) placeItems(animate = false)
    }

    private fun placeItems(animate: Boolean) {
        itemViews.forEachIndexed { index, view -> if (view !== dragged) place(view, index, animate) }
    }

    private fun place(view: View, index: Int, animate: Boolean) {
        val angle = PieMenuEditorGeometry.angles(itemViews.size)[index]
        val x = PieMenuGeometry.offsetX(ring.ringRadius, angle)
        val y = PieMenuGeometry.offsetY(ring.ringRadius, angle)
        view.animate().cancel()
        if (animate) {
            view.animate().translationX(x).translationY(y).scaleX(1f).scaleY(1f).setDuration(MOVE_MS).start()
        } else {
            view.translationX = x
            view.translationY = y
            view.scaleX = 1f
            view.scaleY = 1f
        }
    }

    /** From the centre of an item to the edges of its view, which has room for all of the ×. */
    private fun itemExtent(): Float = max(ring.itemRadius, ring.itemRadius * BADGE_OFFSET + dp(BADGE_TOUCH_DP) / 2f)

    // --- Dragging --------------------------------------------------------------------------------

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                pressed = itemAt(ev.x - width / 2f, ev.y - height / 2f)
            }
            // A drag may also begin on the × of an item.
            MotionEvent.ACTION_MOVE -> return startDragIfMoved(ev)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pressed = null
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return pressed != null
            MotionEvent.ACTION_MOVE -> if (dragged != null || startDragIfMoved(event)) dragTo(event.x, event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                endDrag()
                pressed = null
            }
        }
        return true
    }

    /** The item under a point relative to the centre of the ring. */
    private fun itemAt(x: Float, y: Float): ItemView? {
        fun distance(view: View) = hypot(x - view.translationX, y - view.translationY)
        return itemViews.minByOrNull { distance(it) }
            ?.takeIf { distance(it) <= ring.itemRadius + dp(TOUCH_MARGIN_DP) }
    }

    private fun startDragIfMoved(event: MotionEvent): Boolean {
        val view = pressed ?: return false
        if (hypot(event.x - downX, event.y - downY) <= touchSlop) return false
        parent?.requestDisallowInterceptTouchEvent(true)
        dragged = view
        startX = view.translationX
        startY = view.translationY
        view.animate().cancel()
        view.translationZ = 1f
        view.setHighlighted(true)
        ViewCompat.performHapticFeedback(view, HapticFeedbackConstantsCompat.DRAG_START)
        view.animate().scaleX(DRAG_SCALE).scaleY(DRAG_SCALE).setDuration(SCALE_MS).start()
        return true
    }

    private fun dragTo(x: Float, y: Float) {
        val view = dragged ?: return
        val menu = menu ?: return
        view.translationX = startX + x - downX
        view.translationY = startY + y - downY

        val target = PieMenuGeometry.itemAt(
            dx = x - width / 2f,
            dy = y - height / 2f,
            angles = PieMenuEditorGeometry.angles(itemViews.size),
            deadZone = min(dp(DEAD_ZONE_DP), ring.ringRadius / 2f),
        )
        val from = itemViews.indexOf(view)
        if (target == null || target == from) return
        menu.move(from, target)
        itemViews.add(target, itemViews.removeAt(from))
        ViewCompat.performHapticFeedback(view, HapticFeedbackConstantsCompat.CLOCK_TICK)
        placeItems(animate = true)
    }

    private fun endDrag() {
        val view = dragged ?: return
        dragged = null
        view.setHighlighted(false)
        view.translationZ = 0f
        place(view, itemViews.indexOf(view), animate = true)
        menu?.let(onChanged)
    }

    // --- Views -----------------------------------------------------------------------------------

    private fun dp(value: Float): Float = value * density

    private fun strokeWidth(): Int = density.roundToInt().coerceAtLeast(1)

    private fun exactly(size: Float): Int = MeasureSpec.makeMeasureSpec(size.roundToInt(), MeasureSpec.EXACTLY)

    /** An item as in [PieMenu], drawn here so that it can have any size, and its ×. */
    @SuppressLint("ViewConstructor")
    private inner class ItemView(
        context: Context,
        val item: PieItem,
        private val shortLabel: String,
    ) : ViewGroup(context) {

        private val icon = context.getDrawable(item.icon)!!.mutate()
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeWidth().toFloat()
            color = context.getColor(R.color.border_input)
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

        /** Larger than it looks, to be easy to hit. */
        val removeButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_remove_badge)
            background = null
            scaleType = ImageView.ScaleType.FIT_CENTER
            val padding = dp((BADGE_TOUCH_DP - BADGE_DP) / 2f).roundToInt()
            setPadding(padding, padding, padding, padding)
            contentDescription = context.getString(R.string.cd_menu_edit_remove, context.getString(item.label))
            setOnClickListener { remove(this@ItemView) }
        }

        init {
            setWillNotDraw(false)
            contentDescription = context.getString(item.label)
            addView(removeButton)
            setHighlighted(false)
        }

        fun setHighlighted(on: Boolean) {
            val foreground = context.getColor(if (on) R.color.text_strong else R.color.text_primary)
            fill.color = context.themeColor(if (on) R.attr.themeHighlight else R.attr.themeBarElevated)
            icon.setTint(foreground)
            text.color = foreground
            invalidate()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
            val size = exactly(dp(BADGE_TOUCH_DP))
            removeButton.measure(size, size)
        }

        /** The × is on the edge of the circle, at its top right. */
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val offset = ring.itemRadius * BADGE_OFFSET
            val left = ((r - l - removeButton.measuredWidth) / 2f + offset).roundToInt()
            val top = ((b - t - removeButton.measuredHeight) / 2f - offset).roundToInt()
            removeButton.layout(left, top, left + removeButton.measuredWidth, top + removeButton.measuredHeight)
        }

        override fun onDraw(canvas: Canvas) {
            val centerX = width / 2f
            val centerY = height / 2f
            val radius = ring.itemRadius
            canvas.drawCircle(centerX, centerY, radius, fill)
            canvas.drawCircle(centerX, centerY, radius - stroke.strokeWidth / 2f, stroke)

            // The proportions of the pie menu, so that labels fit at every size.
            val iconSize = radius * ICON_RATIO
            text.textSize = radius * LABEL_RATIO
            val lineHeight = text.fontMetrics.let { it.bottom - it.top }
            val top = centerY - (iconSize + lineHeight) / 2f
            val iconLeft = (centerX - iconSize / 2f).roundToInt()
            icon.setBounds(iconLeft, top.roundToInt(), iconLeft + iconSize.roundToInt(), (top + iconSize).roundToInt())
            icon.draw(canvas)
            canvas.drawText(shortLabel, centerX, top + iconSize - text.fontMetrics.top, text)
        }
    }

    private companion object {
        /** As in [PieMenu]. */
        const val ITEM_RADIUS_DP = 34f
        const val RING_RADIUS_DP = 100f
        const val ICON_RATIO = 22f / 34f
        const val LABEL_RATIO = 10f / 34f
        const val DEAD_ZONE_DP = 36f

        const val GAP_DP = 8f
        const val EDGE_MARGIN_DP = 10f
        const val ADD_RADIUS_DP = 24f
        const val ADD_PADDING_DP = 12f
        const val BADGE_DP = 18f
        const val BADGE_TOUCH_DP = 36f
        /** Compared to the item's radius: at 45 degrees. */
        val BADGE_OFFSET = cos(Math.PI / 4).toFloat()
        const val TOUCH_MARGIN_DP = 6f
        const val DISABLED_ALPHA = 0.35f
        const val DRAG_SCALE = 1.1f
        const val SCALE_MS = 100L
        const val MOVE_MS = 150L
    }
}
