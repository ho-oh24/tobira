package io.github.hooh24.tobira.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.PopupWindow
import androidx.core.graphics.withSave
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.theme.themeColor
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The column of search engines that opens over [anchor] while it is held (#104). It rolls along
 * with the finger, and the engine in the middle, where the icon is, is the one being picked. As
 * the finger covers that, a bubble above the column shows the same engine with its name. Neither
 * the column nor the bubble leaves its place, however far the finger goes. With the address bar at
 * the top of the screen (#138) the column opens lower, as far as it takes to be all on the screen.
 *
 * The list wraps around. The lap the picked engine is in is solid and the ones before and after it
 * are translucent, so that its ends can be seen.
 *
 * It is a window of its own because the lower half lies over the keyboard. The window takes neither
 * focus nor touches: the field keeps its focus, keyboard and selection, and the finger stays with
 * the address bar.
 */
internal class EnginePicker(private val anchor: View) {

    private var popup: PopupWindow? = null
    private var column: ColumnView? = null

    val isShowing: Boolean get() = popup != null

    /** [index] is the engine in use, among [choices]. [keepOnScreen] is for an [anchor] near the top. */
    fun show(choices: List<EngineIcon>, index: Int, rawY: Float, keepOnScreen: Boolean) {
        dismiss()
        if (!anchor.isAttachedToWindow || choices.isEmpty()) return
        val view = ColumnView(anchor, choices, index, rawY, keepOnScreen)
        // As large as the activity's window, so that there is room for the column and the bubble.
        val window = PopupWindow(view, anchor.rootView.width, anchor.rootView.height, false)
        window.isTouchable = false
        window.isClippingEnabled = false
        window.animationStyle = 0
        window.showAtLocation(anchor, Gravity.NO_GRAVITY, 0, 0)
        popup = window
        column = view
        view.expand()
    }

    /** Same engines, possibly with new icons. */
    fun updateChoices(choices: List<EngineIcon>) {
        column?.updateChoices(choices)
    }

    fun moveTo(rawY: Float) {
        column?.moveTo(rawY)
    }

    /** Closes it, returning how many places down the list the finger went; 0 for no change. */
    fun dismiss(): Int {
        val step = column?.step ?: 0
        column?.stop()
        column = null
        popup?.dismiss()
        popup = null
        return step
    }

    @SuppressLint("ViewConstructor")
    private class ColumnView(
        private val anchor: View,
        private var choices: List<EngineIcon>,
        private val index: Int,
        private var rawY: Float,
        private val keepOnScreen: Boolean,
    ) : View(anchor.context) {

        private val density = resources.displayMetrics.density
        private val rowHeight = ROW_HEIGHT_DP * density
        private val sideRows = EngineWheel.sideRows(choices.size)
        private val painter = EngineIconPainter(context)

        private var expansion = 0f
        private var animator: ValueAnimator? = null

        /** Places the finger has moved the list by; positive is down the list. */
        private var position = 0f
        val step: Int get() = EngineWheel.step(position)

        private val anchorLocation = IntArray(2)
        private val ownLocation = IntArray(2)
        private val box = RectF()
        private val slot = RectF()

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.themeColor(R.attr.themeBarElevated)
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
            color = context.getColor(R.color.border_input)
        }
        private val slotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.themeColor(R.attr.themeAccentSurface)
        }
        private val slotStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = SLOT_STROKE_DP * density
            color = context.themeColor(R.attr.themeAccent)
        }
        private val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(R.color.text_strong)
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, NAME_SIZE_SP, resources.displayMetrics)
        }
        private var nameLayout: StaticLayout? = null
        private var nameLabel: String? = null

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun updateChoices(choices: List<EngineIcon>) {
            this.choices = choices
            invalidate()
        }

        fun moveTo(rawY: Float) {
            val before = step
            position = EngineWheel.drag(position, rawY - this.rawY, rowHeight, choices.size)
            this.rawY = rawY
            if (step != before) anchor.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            invalidate()
        }

        fun expand() {
            val expanding = ValueAnimator.ofFloat(0f, 1f).setDuration(EXPAND_MS)
            expanding.interpolator = DecelerateInterpolator()
            expanding.addUpdateListener {
                expansion = it.animatedValue as Float
                invalidate()
            }
            animator = expanding
            expanding.start()
        }

        fun stop() {
            animator?.cancel()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            anchor.getLocationOnScreen(anchorLocation)
            getLocationOnScreen(ownLocation)
            val centerX = anchorLocation[0] - ownLocation[0] + anchor.width / 2f
            val anchorY = anchorLocation[1] - ownLocation[1] + anchor.height / 2f
            // Slides there while it opens.
            val centerY = anchorY + (openCenterY(anchorY) - anchorY) * expansion
            drawColumn(canvas, centerX, centerY)
            drawBubble(canvas, centerX, centerY)
        }

        private fun openCenterY(anchorY: Float): Float {
            if (!keepOnScreen) return anchorY
            val margin = BUBBLE_MARGIN_DP * density
            val halfHeight = rowHeight / 2f + sideRows * rowHeight
            return EngineWheel.centerBelow(anchorY, halfHeight, topInset() + margin, height - margin)
        }

        private fun drawColumn(canvas: Canvas, centerX: Float, centerY: Float) {
            val halfWidth = COLUMN_WIDTH_DP * density / 2f
            val halfHeight = rowHeight / 2f + sideRows * rowHeight * expansion
            val radius = CORNER_RADIUS_DP * density
            box.set(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight)
            canvas.drawRoundRect(box, radius, radius, fillPaint)

            val inset = SLOT_INSET_DP * density
            slot.set(box.left + inset, centerY - rowHeight / 2f + inset, box.right - inset, centerY + rowHeight / 2f - inset)
            canvas.drawRoundRect(slot, radius - inset, radius - inset, slotPaint)

            val save = canvas.save()
            canvas.clipRect(box)
            // One more on each side, rolling in or out.
            for (place in floor(position).toInt() - sideRows..ceil(position).toInt() + sideRows) {
                val icon = choices[(index + place).mod(choices.size)]
                val y = centerY + (place - position) * rowHeight
                val scale = EngineWheel.scale(place, position)
                if (EngineWheel.inCurrentLap(place, step, index, choices.size)) {
                    canvas.withScale(scale, scale, centerX, y) { painter.draw(this, icon, centerX, y) }
                } else {
                    canvas.withSave {
                        saveLayerAlpha(box.left, y - rowHeight / 2f, box.right, y + rowHeight / 2f, OTHER_LAP_ALPHA)
                        withScale(scale, scale, centerX, y) { painter.draw(this, icon, centerX, y) }
                    }
                }
            }
            canvas.restoreToCount(save)
            canvas.drawRoundRect(box, radius, radius, strokePaint)
            // Over everything else, as wide as the column: this one is being picked.
            canvas.drawRoundRect(slot, radius - inset, radius - inset, slotStrokePaint)
        }

        /** Above the column, or beside it where there is no room, as in landscape. */
        private fun drawBubble(canvas: Canvas, centerX: Float, centerY: Float) {
            val icon = choices[(index + step).mod(choices.size)]
            val margin = BUBBLE_MARGIN_DP * density
            val columnLeft = centerX - COLUMN_WIDTH_DP * density / 2f
            val columnRight = centerX + COLUMN_WIDTH_DP * density / 2f
            // Of the opened column, so that the bubble is in its place from the start.
            val columnTop = centerY - rowHeight / 2f - sideRows * rowHeight
            val topLimit = topInset() + margin

            var name = layoutName(icon.label, columnLeft)
            val aboveTop = columnTop - margin - bubbleHeight(name)
            if (aboveTop >= topLimit) {
                drawBubbleAt(canvas, icon, name, columnLeft, aboveTop)
            } else {
                val left = columnRight + margin
                name = layoutName(icon.label, left)
                val top = centerY - rowHeight / 2f - margin - bubbleHeight(name)
                drawBubbleAt(canvas, icon, name, left, top.coerceAtLeast(topLimit))
            }
        }

        private fun drawBubbleAt(canvas: Canvas, icon: EngineIcon, name: StaticLayout, left: Float, top: Float) {
            val padding = BUBBLE_PADDING_DP * density
            val iconSize = BUBBLE_ICON_SIZE_DP * density
            val textLeft = left + padding + iconSize + padding
            val textWidth = (0 until name.lineCount).maxOf(name::getLineWidth).coerceAtMost(name.width.toFloat())
            box.set(left, top, textLeft + textWidth + padding, top + bubbleHeight(name))
            val radius = CORNER_RADIUS_DP * density
            canvas.drawRoundRect(box, radius, radius, fillPaint)
            canvas.drawRoundRect(box, radius, radius, strokePaint)
            canvas.withTranslation(left + padding + iconSize / 2f, box.centerY()) {
                val scale = BUBBLE_ICON_SIZE_DP / EngineIconPainter.ICON_SIZE_DP
                scale(scale, scale)
                painter.draw(this, icon, 0f, 0f)
            }
            canvas.withTranslation(textLeft, box.centerY() - name.height / 2f) { name.draw(this) }
        }

        private fun bubbleHeight(name: StaticLayout): Float =
            maxOf(name.height.toFloat(), BUBBLE_ICON_SIZE_DP * density) + 2 * BUBBLE_PADDING_DP * density

        /** [label] as it fits in a bubble starting at [left]: on a second line, then cut off. */
        private fun layoutName(label: String, left: Float): StaticLayout {
            val taken = left + (3 * BUBBLE_PADDING_DP + BUBBLE_ICON_SIZE_DP + BUBBLE_MARGIN_DP) * density
            val room = (width - taken).toInt().coerceAtLeast(1)
            nameLayout?.let { if (it.width == room && nameLabel == label) return it }
            // A label is one line in the settings, but nothing keeps a line break out of it.
            val text = label.replace('\n', ' ')
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, namePaint, room)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setMaxLines(NAME_MAX_LINES)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
            nameLabel = label
            nameLayout = layout
            return layout
        }

        /** The status bar and the like, which the window lies under. */
        private fun topInset(): Int = ViewCompat.getRootWindowInsets(anchor)
            ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            ?.top ?: 0
    }

    /** Sizes and times to adjust the feel with. */
    private companion object {
        /** Also how far the finger moves per engine, so that the column stays under it. */
        const val ROW_HEIGHT_DP = 44f
        const val COLUMN_WIDTH_DP = 44f
        const val CORNER_RADIUS_DP = 10f
        const val SLOT_INSET_DP = 1f
        const val SLOT_STROKE_DP = 2f
        const val EXPAND_MS = 90L
        /** Out of 255, for the laps other than the current one. */
        const val OTHER_LAP_ALPHA = 90
        const val NAME_SIZE_SP = 17f
        const val NAME_MAX_LINES = 2
        const val BUBBLE_ICON_SIZE_DP = 24f
        const val BUBBLE_PADDING_DP = 10f
        const val BUBBLE_MARGIN_DP = 8f
    }
}

/**
 * The arithmetic of [EnginePicker]'s column. Places are counted down the list from the engine in
 * use, going on past its ends into further laps.
 */
internal object EngineWheel {
    private const val MAX_SIDE_ROWS = 3

    /** Of the icon in the middle, compared to the others. */
    private const val PICKED_SCALE = 1.5f

    /** Rows above and below the middle one: enough to show the whole lap from either of its ends. */
    fun sideRows(count: Int): Int = (count - 1).coerceIn(0, MAX_SIDE_ROWS)

    /**
     * Where the list gets to from [position] as the finger moves by [deltaY]. Moving up brings up
     * what is below: the list stays under the finger. It stops after one lap either way, where the
     * engine in use comes round again, and turning back from there moves it at once.
     */
    fun drag(position: Float, deltaY: Float, rowHeight: Float, count: Int): Float =
        (position - deltaY / rowHeight).coerceIn(-count.toFloat(), count.toFloat())

    /** How large the icon at [place] is drawn: it grows as it rolls into the middle. */
    fun scale(place: Int, position: Float): Float =
        1f + (PICKED_SCALE - 1f) * (1f - abs(place - position)).coerceAtLeast(0f)

    /**
     * The middle of a column reaching [halfHeight] either way that belongs at [anchorY] but must not
     * go above [top]. Down to [bottom] only as far as that leaves the anchor's place.
     */
    fun centerBelow(anchorY: Float, halfHeight: Float, top: Float, bottom: Float): Float =
        maxOf(anchorY, minOf(top + halfHeight, bottom - halfHeight))

    /** The place nearest the middle; a finger that has hardly moved stays on the engine in use. */
    fun step(position: Float): Int = position.roundToInt()

    /**
     * Whether [place] is in the same lap of the settings' list as [step], the one in the middle.
     * [index] is where the engine in use, place 0, is in that list.
     */
    fun inCurrentLap(place: Int, step: Int, index: Int, count: Int): Boolean =
        (index + place).floorDiv(count) == (index + step).floorDiv(count)
}

/** Draws an [EngineIcon] around a point. */
internal class EngineIconPainter(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val iconSize = ICON_SIZE_DP * density
    private val cornerRadius = CORNER_RADIUS_DP * density
    private val bounds = RectF()

    private val faviconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.border_input)
    }
    private val initialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.text_primary)
        textAlign = Paint.Align.CENTER
        textSize = INITIAL_SIZE_DP * density
        typeface = Typeface.DEFAULT_BOLD
    }

    fun draw(canvas: Canvas, icon: EngineIcon, centerX: Float, centerY: Float) {
        val favicon = icon.favicon
        if (favicon != null) {
            val scale = iconSize / maxOf(favicon.width, favicon.height)
            val halfWidth = favicon.width * scale / 2f
            val halfHeight = favicon.height * scale / 2f
            bounds.set(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight)
            canvas.drawBitmap(favicon, null, bounds, faviconPaint)
        } else {
            val half = iconSize / 2f
            bounds.set(centerX - half, centerY - half, centerX + half, centerY + half)
            canvas.drawRoundRect(bounds, cornerRadius, cornerRadius, platePaint)
            val baseline = centerY - (initialPaint.ascent() + initialPaint.descent()) / 2f
            canvas.drawText(icon.initial, centerX, baseline, initialPaint)
        }
    }

    companion object {
        const val ICON_SIZE_DP = 20f
        private const val INITIAL_SIZE_DP = 12f
        private const val CORNER_RADIUS_DP = 4f
    }
}
