package io.github.hooh24.tobira.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.HeldTouch
import io.github.hooh24.tobira.theme.themeColor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Pie menu for a long-pressed image (#44), link (#60) or split (#100), for the home button (#105) or
 * the URL (#141). The finger that opened it picks an item by sliding towards it and lifting. Having
 * moved, but lifted at no item, such as back at the centre, it closes the menu. Without having moved,
 * the menu stays and takes taps, and one anywhere else closes it.
 */
class PieMenu(private val activity: Activity) {

    class Item(
        val label: String,
        val description: String,
        val icon: Icon,
        val action: () -> Unit,
    )

    sealed interface Icon {
        class Symbol(@DrawableRes val id: Int) : Icon
        class Picture(val bitmap: Bitmap) : Icon
        class Letter(val text: String) : Icon
    }

    /** An item of the app's own, with a label known to fit. */
    fun item(@StringRes label: Int, @StringRes description: Int, @DrawableRes icon: Int, action: () -> Unit) =
        Item(activity.getString(label), activity.getString(description), Icon.Symbol(icon), action)

    private var overlay: Overlay? = null
    private var heldTouch: HeldTouch? = null

    val isShowing: Boolean get() = overlay != null

    /**
     * Returns false, showing nothing, when the window is too small to show every item.
     * [fanInOrder]: see [PieMenuGeometry.layout].
     */
    fun show(items: List<Item>, touch: HeldTouch, fanInOrder: Boolean = false): Boolean {
        dismiss()
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
        val density = activity.resources.displayMetrics.density
        val location = IntArray(2).also { root.getLocationOnScreen(it) }
        val insets = ViewCompat.getRootWindowInsets(root)?.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
        )
        val margin = EDGE_MARGIN_DP * density
        val centerX = touch.startRawX - location[0]
        val centerY = touch.startRawY - location[1]
        val bounds = PieMenuGeometry.Bounds(
            left = (insets?.left ?: 0) + margin,
            top = (insets?.top ?: 0) + margin,
            right = root.width - (insets?.right ?: 0) - margin,
            bottom = root.height - (insets?.bottom ?: 0) - margin,
        )
        val (size, pieLayout) = SIZES.firstNotNullOfOrNull { size ->
            PieMenuGeometry.layout(
                count = items.size,
                cx = centerX,
                cy = centerY,
                bounds = bounds,
                itemRadius = size.itemRadiusDp * density,
                gap = size.gapDp * density,
                baseRadius = RING_RADIUS_DP * density,
                maxRadius = size.maxRingRadiusDp * density,
                fanInOrder = fanInOrder,
            )?.let { size to it }
        } ?: return false

        val view = Overlay(activity, items, size, pieLayout, centerX, centerY, density)
        overlay = view
        root.addView(
            view,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(FADE_IN_MS).start()

        if (touch.isFinished) {
            view.waitForTap()
            return true
        }
        heldTouch = touch
        val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
        touch.setListener(object : HeldTouch.Listener {
            private var moved = false

            override fun onMove(rawX: Float, rawY: Float) {
                val dx = rawX - touch.startRawX
                val dy = rawY - touch.startRawY
                if (hypot(dx, dy) > touchSlop) moved = true
                view.highlight(view.itemTowards(dx, dy))
                if (moved) view.showCloseButton(aimedAt = view.isAtCentre(dx, dy))
            }

            override fun onRelease(rawX: Float, rawY: Float) {
                heldTouch = null
                val index = view.itemTowards(rawX - touch.startRawX, rawY - touch.startRawY)
                when {
                    index != null -> select(items[index])
                    moved -> dismiss()
                    else -> view.waitForTap()
                }
            }

            override fun onCancel() = dismiss()
        })
        return true
    }

    fun dismiss() {
        heldTouch?.setListener(null)
        heldTouch = null
        val view = overlay ?: return
        overlay = null
        view.animate().cancel()
        (view.parent as? ViewGroup)?.removeView(view)
    }

    private fun select(item: Item) {
        dismiss()
        // After the current touch dispatch: the action may switch tabs and destroy the WebView.
        activity.window.decorView.post { if (!activity.isDestroyed) item.action() }
    }

    @SuppressLint("ViewConstructor")
    private inner class Overlay(
        context: Context,
        items: List<Item>,
        private val size: Size,
        private val pieLayout: PieMenuGeometry.Layout,
        centerX: Float,
        centerY: Float,
        private val density: Float,
    ) : FrameLayout(context) {

        private var waitingForTap = false
        private var highlighted: Int? = null
        private var closeAimedAt = false

        /** Appears once the finger moves or is lifted; until then it would be hidden under it. */
        private val closeButton = ImageView(context).apply {
            setImageResource(R.drawable.ic_close)
            imageTintList = ColorStateList.valueOf(context.getColor(R.color.text_secondary))
            val padding = (12 * density).roundToInt()
            setPadding(padding, padding, padding, padding)
            background = circle(R.attr.themeBarElevated)
            contentDescription = context.getString(R.string.cd_dismiss_restore)
            setOnClickListener { dismiss() }
            visibility = INVISIBLE
        }

        private val itemViews: List<PieItemView> = items.map { item ->
            PieItemView(context, item).apply { setOnClickListener { select(item) } }
        }

        init {
            setBackgroundColor(context.getColor(R.color.scrim_pie_menu))
            setOnClickListener { dismiss() }
            addCentered(closeButton, centerX, centerY, CLOSE_RADIUS_DP * density)
            itemViews.forEachIndexed { index, view ->
                val angle = pieLayout.angles[index]
                addCentered(
                    view,
                    centerX + PieMenuGeometry.offsetX(pieLayout.radius, angle),
                    centerY + PieMenuGeometry.offsetY(pieLayout.radius, angle),
                    size.itemRadiusDp * density,
                )
            }
        }

        fun itemTowards(dx: Float, dy: Float): Int? =
            PieMenuGeometry.itemAt(dx, dy, pieLayout.angles, DEAD_ZONE_DP * density)

        fun isAtCentre(dx: Float, dy: Float): Boolean = hypot(dx, dy) < DEAD_ZONE_DP * density

        /** [aimedAt]: lifting the finger now closes the menu. */
        fun showCloseButton(aimedAt: Boolean) {
            closeButton.visibility = VISIBLE
            if (aimedAt == closeAimedAt) return
            closeAimedAt = aimedAt
            closeButton.background = circle(if (aimedAt) R.attr.themeHighlight else R.attr.themeBarElevated)
        }

        fun highlight(index: Int?) {
            if (index == highlighted) return
            highlighted = index
            itemViews.forEachIndexed { i, view -> view.setHighlighted(i == index) }
            if (index != null) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }

        fun waitForTap() {
            highlight(null)
            waitingForTap = true
            showCloseButton(aimedAt = false)
        }

        /** Other fingers do nothing while the one that opened the menu is still choosing. */
        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = !waitingForTap

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean =
            if (waitingForTap) super.onTouchEvent(event) else true

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            // Rotated or resized: the positions no longer match the window.
            if (oldw != 0 && oldh != 0) post { if (this@PieMenu.overlay === this) dismiss() }
        }

        @SuppressLint("RtlHardcoded")
        private fun addCentered(view: View, x: Float, y: Float, radius: Float) {
            val size = (radius * 2).roundToInt()
            val params = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.LEFT)
            params.leftMargin = (x - radius).roundToInt()
            params.topMargin = (y - radius).roundToInt()
            addView(view, params)
        }

        private fun circle(@AttrRes fill: Int) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.themeColor(fill))
            setStroke(density.roundToInt().coerceAtLeast(1), context.getColor(R.color.border_input))
        }

        private inner class PieItemView(context: Context, item: Item) : LinearLayout(context) {
            private val icon = iconView(item.icon)
            private val tinted = item.icon is Icon.Symbol
            private val label = TextView(context)

            init {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                contentDescription = item.description

                val iconSize = (size.iconDp * density).roundToInt()
                addView(icon, LinearLayout.LayoutParams(iconSize, iconSize))

                label.text = item.label
                // dp, not sp: the circle has a fixed size.
                label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size.labelDp)
                label.isSingleLine = true
                if (item.icon !is Icon.Symbol) {
                    // A page title, of any length.
                    label.ellipsize = TextUtils.TruncateAt.END
                    label.maxWidth = (size.itemRadiusDp * TITLE_WIDTH_RATIO * density).roundToInt()
                }
                label.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                addView(
                    label,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                )
                setHighlighted(false)
            }

            private fun iconView(icon: Icon): View = when (icon) {
                is Icon.Symbol -> ImageView(context).apply { setImageResource(icon.id) }
                is Icon.Picture -> ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageDrawable(
                        RoundedBitmapDrawableFactory.create(resources, icon.bitmap).apply {
                            cornerRadius = minOf(icon.bitmap.width, icon.bitmap.height) * PICTURE_CORNER_RATIO
                        },
                    )
                }
                is Icon.Letter -> TextView(context).apply {
                    text = icon.text
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    typeface = Typeface.DEFAULT_BOLD
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, size.iconDp * LETTER_RATIO)
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            }

            fun setHighlighted(on: Boolean) {
                background = circle(if (on) R.attr.themeHighlight else R.attr.themeBarElevated)
                val foreground = context.getColor(if (on) R.color.text_strong else R.color.text_primary)
                when (icon) {
                    is TextView -> icon.setTextColor(foreground)
                    is ImageView -> if (tinted) icon.imageTintList = ColorStateList.valueOf(foreground)
                }
                label.setTextColor(foreground)
            }

            override fun dispatchSetPressed(pressed: Boolean) {
                super.dispatchSetPressed(pressed)
                setHighlighted(pressed)
            }
        }
    }

    private class Size(
        val itemRadiusDp: Float,
        val gapDp: Float,
        val maxRingRadiusDp: Float,
        val iconDp: Float,
        val labelDp: Float,
    )

    private companion object {
        /** The smaller one is for many items near an edge: an image in a link has up to 7 (#117). */
        val SIZES = listOf(
            Size(itemRadiusDp = 34f, gapDp = 6f, maxRingRadiusDp = 260f, iconDp = 22f, labelDp = 10f),
            Size(itemRadiusDp = 28f, gapDp = 2f, maxRingRadiusDp = 300f, iconDp = 20f, labelDp = 9f),
        )
        const val RING_RADIUS_DP = 100f
        /** Width of a title compared to the item's radius; the circle is narrower down there. */
        const val TITLE_WIDTH_RATIO = 1.55f
        const val LETTER_RATIO = 0.8f
        const val PICTURE_CORNER_RATIO = 0.2f
        const val CLOSE_RADIUS_DP = 22f
        const val DEAD_ZONE_DP = 36f
        const val EDGE_MARGIN_DP = 6f
        const val FADE_IN_MS = 90L
    }
}
