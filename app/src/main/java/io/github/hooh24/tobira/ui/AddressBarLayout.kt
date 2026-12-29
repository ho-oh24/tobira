package io.github.hooh24.tobira.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import androidx.core.view.children
import androidx.core.view.isVisible
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.HeldTouch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** The feel of switching tabs by swiping the address bar (#77); adjust it here. */
internal object TabSwipeTuning {
    /** Between the bars of neighbouring tabs. */
    const val GAP_DP = 4f
    /** For what is left of the way once the finger lifts. The tab itself switches at once. */
    const val SETTLE_MS = 120L
    /** Higher covers more of the way at the start. */
    const val SETTLE_DECELERATION = 1.5f
    /** Sideways travel that switches tabs however slow it is. */
    const val THRESHOLD_DP = 44f
    /** From this speed on, a flick switches without reaching the threshold, and one back cancels. */
    const val FLING_DP_PER_S = 300f
    /** How much more sideways than up or down a drag has to be. */
    const val HORIZONTAL_BIAS = 1.2f
    /** How much of the finger's way the bar follows with no other tab to go to. */
    const val NO_TAB_DRAG_RATIO = 0.2f
}

/** What the address bar of a tab that is not in front looks like. */
class AddressBarPreview(
    /** Empty shows the hint. */
    val text: String,
    /** At the left end, if any. */
    @DrawableRes val siteIcon: Int?,
    /** From the site icon, or the left end without one, to the text. */
    val textPaddingPx: Int,
    /** The button at the right end, and its icon. */
    val endButton: ImageButton,
    @DrawableRes val endIcon: Int,
    @DrawableRes val fieldBackground: Int,
)

/**
 * The address bar row. A horizontal swipe starting anywhere on it, buttons included, switches tabs
 * Via-style with wrap-around, or opens a new one after the last tab (#99), and a long press on the URL opens a menu (#34). Both are disabled
 * while the URL is being edited so cursor movement and text selection are never intercepted.
 *
 * The whole row follows the finger, with the rows of the neighbouring tabs right next to it. The
 * tab switches as the finger lifts, and the rest of the way is only for show: it can be touched and
 * swiped again meanwhile (#77).
 *
 * A swipe towards the page opens the ≡ menu (#173). One from the home button is a menu of its own, which
 * holding the button opens too (#105).
 *
 * While editing, only the [EngineSwitcherView] at the left end takes the finger, for sliding up and
 * down (#104).
 */
class AddressBarLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** Whether a swipe to the next (+1) or the previous (-1) tab leads anywhere. */
    var canSwitchTab: (direction: Int) -> Boolean = { false }
    var onSwipeToNextTab: () -> Unit = {}
    var onSwipeToPreviousTab: () -> Unit = {}

    /** The touch goes on to the menu this opens (#141). */
    var onUrlLongPress: (HeldTouch) -> Unit = {}

    /** Decides which way the page is (#138). [BarPlacement] puts the bar in its place. */
    var position = AddressBarPosition.DEFAULT
        set(value) {
            field = value
            engineSwitcher.atTop = value == AddressBarPosition.TOP
        }

    /** Null leaves swipes towards the page alone. */
    var onSwipeToPage: (() -> Unit)? = null

    /**
     * The home button was slid from towards the page, or held. The touch goes on to the menu this opens; false
     * when there is none, and the gesture stays what it would be without it.
     */
    var onHomeMenu: (HeldTouch) -> Boolean = { false }

    /** The bar that many places after the current one, as swiping there leads to. Runs while drawing. */
    var previewTab: (step: Int) -> AddressBarPreview? = { null }

    private lateinit var urlField: View
    private lateinit var urlInput: EditText
    private lateinit var homeButton: View
    private lateinit var siteInfoButton: ImageButton
    private lateinit var engineSwitcher: EngineSwitcherView

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val swipeThresholdPx = TabSwipeTuning.THRESHOLD_DP * density
    private val flingVelocityPx = TabSwipeTuning.FLING_DP_PER_S * density
    private val settleInterpolator = DecelerateInterpolator(TabSwipeTuning.SETTLE_DECELERATION)

    private var velocityTracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var dragStartX = 0f

    /** Where the bar was as the drag began: not at rest if the last swipe was still settling. */
    private var dragStartOffset = 0f

    /** The current gesture may still become (or already is) a drag. */
    private var tracking = false
    private var dragging = false

    /** The current gesture was a swipe to the page; the rest of it is nobody's. */
    private var swipedToPage = false
    private val swipeToPageThresholdPx = TabBarRow.SWIPE_DP * density

    /** The current gesture began on the home button and may still open its menu. */
    private var onHome = false
    private var fingerDown = false

    /** The current gesture opened the menu of the home button or the URL, and belongs to it. */
    private var menuTouch: HeldTouch? = null
    private val homeSlideThresholdPx = HOME_SLIDE_DP * density

    /** Set once the long-press menu opened: the rest of the gesture must not focus the field. */
    private var longPressed = false

    /** The current gesture began on the engine icon and is its own. */
    private var onEngineIcon = false

    /**
     * How far the row is drawn from its place. Only drawn: the views stay put, so that a tap finds
     * the field and the buttons where they are about to be.
     */
    private var offset = 0f
    private var animator: ValueAnimator? = null

    /**
     * The bar just swiped away, on its way out while settling, and its place from the current one.
     * After wrapping around, swiping back there would not lead to it (#99).
     */
    private var leaving: AddressBarPreview? = null
    private var leavingStep = 0

    /** From one tab's bar to the next one's. */
    private val span: Float get() = width + TabSwipeTuning.GAP_DP * density

    private val previewPaint = TextPaint()
    private val previewIcons = HashMap<Int, Drawable>()
    private val tempRect = Rect()

    override fun onFinishInflate() {
        super.onFinishInflate()
        urlField = findViewById(R.id.urlField)
        urlInput = findViewById(R.id.urlInput)
        homeButton = findViewById(R.id.btnHome)
        siteInfoButton = findViewById(R.id.btnSiteInfo)
        engineSwitcher = findViewById(R.id.engineSwitcher)
        homeButton.setOnLongClickListener { holdHome() }
        urlInput.setOnLongClickListener {
            if (urlInput.hasFocus()) return@setOnLongClickListener false
            longPressed = true
            tracking = false
            val touch = heldTouchOn(urlInput)
            if (!touch.isFinished) menuTouch = touch
            onUrlLongPress(touch)
            true
        }
    }

    /** Not while editing: the keyboard is in the way, and the button is there to leave the field. */
    private fun openHomeMenu(touch: HeldTouch): Boolean {
        onHome = false
        if (urlInput.hasFocus() || !onHomeMenu(touch)) return false
        tracking = false
        if (!touch.isFinished) menuTouch = touch
        return true
    }

    private fun holdHome(): Boolean {
        if (fingerDown && (!onHome || dragging)) return false
        return openHomeMenu(heldTouchOn(homeButton))
    }

    private fun heldTouchOn(view: View): HeldTouch {
        if (fingerDown) return HeldTouch(downX, downY)
        // Held by a keyboard or an accessibility service.
        val location = IntArray(2).also { view.getLocationOnScreen(it) }
        return HeldTouch.released(location[0] + view.width / 2f, location[1] + view.height / 2f)
    }

    private fun isOnHome(event: MotionEvent): Boolean {
        if (!homeButton.isVisible) return false
        val x = event.x.toInt()
        val y = event.y.toInt()
        return x in homeButton.left until homeButton.right && y in 0 until height
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        velocityTracker?.recycle()
        velocityTracker = null
        moveTo(0f)
        super.onDetachedFromWindow()
    }

    /** The engine icon with the space around it, out to the edge of the bar; null while not shown. */
    private fun engineIconArea(): Rect? {
        if (!urlInput.hasFocus() || !engineSwitcher.isVisible || engineSwitcher.width == 0) return null
        tempRect.set(0, 0, engineSwitcher.width, engineSwitcher.height)
        offsetDescendantRectToMyCoords(engineSwitcher, tempRect)
        tempRect.set(0, 0, tempRect.right, height)
        return tempRect
    }

    /** The one place every event passes exactly once, whoever ends up handling it. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            fingerDown = true
            menuTouch = null
            velocityTracker?.recycle()
            velocityTracker = VelocityTracker.obtain()
        }
        velocityTracker?.addMovement(event)
        val handled = super.dispatchTouchEvent(event)
        menuTouch?.dispatch(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            fingerDown = false
            menuTouch = null
            velocityTracker?.recycle()
            velocityTracker = null
        }
        return handled
    }

    /**
     * Takes the gesture over from the field and the buttons once it is a sideways drag; taps stay
     * theirs. After a long press it takes over too: a plain UP would make the field take focus and
     * open the keyboard, while an intercepted one reaches it as a CANCEL.
     */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                longPressed = false
                dragging = false
                swipedToPage = false
                tracking = !urlInput.hasFocus()
                onHome = tracking && isOnHome(event)
                onEngineIcon = engineIconArea()?.contains(event.x.toInt(), event.y.toInt()) == true
                downX = event.rawX
                downY = event.rawY
            }

            MotionEvent.ACTION_MOVE -> {
                maybeStartDrag(event)
                maybeOpenHomeMenu(event)
                maybeSwipeToPage(event)
            }
            // The finger being followed left while another stays down.
            MotionEvent.ACTION_POINTER_UP -> if (event.actionIndex == 0) tracking = false
        }
        return dragging || menuTouch != null || swipedToPage || longPressed || onEngineIcon
    }

    @SuppressLint("ClickableViewAccessibility") // Tabs can also be switched from the tab bar.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (onEngineIcon) {
            engineSwitcher.onPickEvent(event)
            return true
        }
        if (dragging && urlInput.hasFocus()) cancelDrag()
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                maybeStartDrag(event)
                maybeOpenHomeMenu(event)
                maybeSwipeToPage(event)
                if (dragging) {
                    val dragged = event.rawX - dragStartX
                    val canSwitch = canSwitchTab(if (dragged < 0f) 1 else -1)
                    moveTo(dragStartOffset + dragOffset(dragged, canSwitch))
                }
            }

            MotionEvent.ACTION_UP -> if (dragging) endDrag(event) else tracking = false
            MotionEvent.ACTION_POINTER_UP -> if (event.actionIndex == 0) cancelDrag()
            MotionEvent.ACTION_CANCEL -> cancelDrag()
        }
        return true
    }

    private fun maybeStartDrag(event: MotionEvent) {
        if (!tracking || dragging || longPressed || urlInput.hasFocus()) return
        if (!isHorizontalDrag(event.rawX - downX, event.rawY - downY, touchSlop)) return
        dragging = true
        dragStartX = event.rawX
        // Picks the bar up where it is, even if it is still settling.
        animator?.cancel()
        dragStartOffset = offset
        leaving = null
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun maybeOpenHomeMenu(event: MotionEvent) {
        if (!onHome || !tracking || dragging) return
        if (!position.isSwipeToPage(event.rawX - downX, event.rawY - downY, homeSlideThresholdPx)) return
        openHomeMenu(HeldTouch(downX, downY))
    }

    private fun maybeSwipeToPage(event: MotionEvent) {
        val action = onSwipeToPage ?: return
        if (!tracking || dragging || longPressed || urlInput.hasFocus()) return
        if (!position.isSwipeToPage(event.rawX - downX, event.rawY - downY, swipeToPageThresholdPx)) return
        tracking = false
        swipedToPage = true
        action()
    }

    private fun endDrag(event: MotionEvent) {
        val direction = swipeDirection(event.rawX - downX, releaseVelocity(), swipeThresholdPx, flingVelocityPx)
        if (direction == 0 || !canSwitchTab(direction)) {
            cancelDrag()
            return
        }
        tracking = false
        dragging = false
        leaving = previewTab(0)
        leavingStep = -direction
        if (direction > 0) onSwipeToNextTab() else onSwipeToPreviousTab()
        // The new tab's bar is where its preview was, and goes on from there.
        moveTo(offset + direction * span)
        settle()
    }

    private fun cancelDrag() {
        val wasDragging = dragging
        tracking = false
        dragging = false
        if (wasDragging) settle()
    }

    private fun releaseVelocity(): Float {
        val tracker = velocityTracker ?: return 0f
        tracker.computeCurrentVelocity(1000)
        return tracker.xVelocity
    }

    private fun settle() {
        animator?.cancel()
        if (offset == 0f) return
        val settling = ValueAnimator.ofFloat(offset, 0f).setDuration(TabSwipeTuning.SETTLE_MS)
        settling.interpolator = settleInterpolator
        settling.addUpdateListener { moveTo(it.animatedValue as Float) }
        animator = settling
        settling.start()
    }

    private fun moveTo(value: Float) {
        if (offset == value) return
        offset = value
        if (value == 0f) leaving = null
        invalidate()
    }

    /** At rest this is the plain row; away from it, the bars of other tabs fill what it leaves open. */
    override fun dispatchDraw(canvas: Canvas) {
        if (offset == 0f) {
            super.dispatchDraw(canvas)
            return
        }
        val save = canvas.save()
        canvas.translate(offset, 0f)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
        for (step in visibleSteps(offset, width.toFloat(), span)) {
            if (step == 0) continue
            val preview = leaving?.takeIf { step == leavingStep } ?: previewTab(step) ?: continue
            val previewSave = canvas.save()
            canvas.translate(offset + step * span, 0f)
            drawPreview(canvas, preview)
            canvas.restoreToCount(previewSave)
        }
    }

    /** The color theme changed (#106). */
    fun refreshColors() {
        previewIcons.clear()
        engineSwitcher.refreshColors()
        invalidate()
    }

    /** Only the URL field differs between tabs; the buttons are the row's own, drawn once more. */
    private fun drawPreview(canvas: Canvas, preview: AddressBarPreview) {
        for (child in children) {
            if (child !== urlField && child.isVisible) drawChild(canvas, child, drawingTime)
        }
        canvas.withTranslation(urlField.left.toFloat(), urlField.top.toFloat()) {
            previewIcons.getOrPut(preview.fieldBackground) { context.getDrawable(preview.fieldBackground)!!.mutate() }.let {
                it.setBounds(0, 0, urlField.width, urlField.height)
                it.draw(this)
            }
            var textLeft = preview.textPaddingPx
            if (preview.siteIcon != null) {
                drawIcon(this, siteInfoButton, preview.siteIcon, 0)
                textLeft += siteInfoButton.layoutParams.width
            }
            val endLeft = urlField.width - preview.endButton.layoutParams.width
            drawIcon(this, preview.endButton, preview.endIcon, endLeft)
            drawUrl(this, preview.text, textLeft, endLeft - urlInput.paddingRight)
        }
    }

    /** [icon] as [button] would show it with its left edge at [left] in the field. */
    private fun drawIcon(canvas: Canvas, button: ImageButton, @DrawableRes icon: Int, left: Int) {
        val drawable = previewIcons.getOrPut(icon) { context.getDrawable(icon)?.mutate() ?: return }
        drawable.setTintList(button.imageTintList)
        val width = button.layoutParams.width - button.paddingLeft - button.paddingRight
        val height = urlField.height - button.paddingTop - button.paddingBottom
        // Icons keep their shape however high the bar is (#162).
        val size = minOf(width, height).coerceAtLeast(0)
        val iconLeft = left + button.paddingLeft + (width - size) / 2
        val iconTop = button.paddingTop + (height - size) / 2
        drawable.setBounds(iconLeft, iconTop, iconLeft + size, iconTop + size)
        drawable.draw(canvas)
    }

    /** Like the field itself, cuts long text off rather than ending it with an ellipsis. */
    private fun drawUrl(canvas: Canvas, text: String, left: Int, right: Int) {
        if (right <= left) return
        previewPaint.set(urlInput.paint)
        previewPaint.color = if (text.isEmpty()) urlInput.currentHintTextColor else urlInput.currentTextColor
        val shown = text.ifEmpty { urlInput.hint?.toString().orEmpty() }
        val baseline = (urlInput.top + urlInput.baseline).toFloat()
        canvas.withClip(left, 0, right, urlField.height) {
            drawText(shown, 0, minOf(shown.length, MAX_PREVIEW_CHARS), left.toFloat(), baseline, previewPaint)
        }
    }

    companion object {
        /** Far enough not to be a careless tap on the home button. */
        private const val HOME_SLIDE_DP = 12f

        /** More than fits in the field; a data: URL can be megabytes long. */
        private const val MAX_PREVIEW_CHARS = 300

        /** Past the touch slop and clearly more sideways than up or down. */
        internal fun isHorizontalDrag(dx: Float, dy: Float, touchSlop: Int): Boolean =
            abs(dx) > touchSlop && abs(dx) > abs(dy) * TabSwipeTuning.HORIZONTAL_BIAS

        /**
         * +1 for the next tab (swiped left), -1 for the previous one, 0 to stay: not far enough
         * and not a flick, or flicked back the way it came.
         */
        internal fun swipeDirection(dx: Float, velocityX: Float, thresholdPx: Float, flingVelocityPx: Float): Int {
            val flung = abs(velocityX) >= flingVelocityPx
            val sameWay = dx * velocityX > 0f
            return when {
                flung && !sameWay -> 0
                !flung && abs(dx) < thresholdPx -> 0
                dx < 0f -> 1
                else -> -1
            }
        }

        /** With no other tab to go to, the contents only give a little. */
        internal fun dragOffset(dragged: Float, canSwitchTab: Boolean): Float =
            if (canSwitchTab) dragged else dragged * TabSwipeTuning.NO_TAB_DRAG_RATIO

        /**
         * The tabs, counted from the current one, whose bars show in a row [width] wide when the
         * current one's is [offset] from its place and they are [span] apart.
         */
        internal fun visibleSteps(offset: Float, width: Float, span: Float): IntRange {
            val first = floor((-width - offset) / span).toInt() + 1
            val last = ceil((width - offset) / span).toInt() - 1
            return first..last
        }
    }
}
