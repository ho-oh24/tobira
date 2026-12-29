package io.github.hooh24.tobira.ui

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityManager
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import androidx.core.animation.doOnEnd
import androidx.core.content.getSystemService
import androidx.core.graphics.Insets
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.hooh24.tobira.R
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the floating ≡ menu goes (#173), in pixels. */
internal object FloatingMenuGeometry {
    /** Between the address bar and the menu. */
    const val GAP_DP = 6f
    /** To the edges of the screen. */
    const val MARGIN_DP = 8f
    /** Two rows of tiles, and enough of a third to see that there is more. */
    const val COMPACT_HEIGHT_DP = 152f
    /** Of the space there is, once the menu has been drawn out. */
    const val MENU_MAX_HEIGHT_RATIO = 0.85f
    /** The items in the menu and, if possible, all that can be added. */
    const val EDITOR_MAX_HEIGHT_RATIO = 0.8f
    /** Pulled this far the menu closes, and drawn out this far it opens up, however slow it was. */
    const val THRESHOLD_DP = 44f
    /** From this speed on a flick does it at once. */
    const val FLING_DP_PER_S = 300f

    /** What the menu may cover from top to bottom. */
    data class Space(val top: Int, val bottom: Int) {
        val height: Int get() = (bottom - top).coerceAtLeast(0)
    }

    /**
     * The space on the page's side of the address bar, which reaches from [barTop] to [barBottom]. The menu is
     * as close to the bar as it gets: at the upper end if the bar is at the top ([atTop]), else at the lower one.
     */
    fun space(
        height: Int,
        insetTop: Int,
        insetBottom: Int,
        barTop: Int?,
        barBottom: Int?,
        atTop: Boolean,
        gap: Int,
        margin: Int,
    ): Space {
        val top = insetTop + margin
        val bottom = height - insetBottom - margin
        return when {
            barTop == null || barBottom == null -> Space(top, bottom)
            atTop -> Space(barBottom + gap, bottom)
            else -> Space(top, barTop - gap)
        }
    }
}

/**
 * Fills the window of the ≡ menu and floats its card next to the address bar (#173). Dragging the tiles towards
 * the page draws the card out to its full height, and dragging them past their end towards the bar takes it
 * along and closes it; see [FloatingMenuDrawer].
 *
 * The contents are always laid out at full height, and the card only shows a part of them. So nothing has to be
 * measured while it changes its size.
 */
class FloatingMenuLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs), NestedScrollingParent3 {

    /** The address bar, in another window of the same activity. Without one the card is at the bottom. */
    private var bar: View? = null

    /** For the editor: room for all the items, and dragging them does not move the card. */
    var editing = false
        set(value) {
            if (field == value) return
            field = value
            if (isLaidOut) heightBefore = drawer.height
            drawer.expanded = false
            drawer.offset = 0f
            requestLayout()
        }

    /** The card was pulled away, or [close] is done. */
    var onClosed: () -> Unit = {}

    private lateinit var scrim: View
    private lateinit var card: View
    private lateinit var tiles: View

    private val density = resources.displayMetrics.density
    private val gap = (FloatingMenuGeometry.GAP_DP * density).roundToInt()
    private val margin = (FloatingMenuGeometry.MARGIN_DP * density).roundToInt()
    private val threshold = FloatingMenuGeometry.THRESHOLD_DP * density
    private val flingVelocity = FloatingMenuGeometry.FLING_DP_PER_S * density

    private var insets = Insets.NONE

    /** Top and bottom of the bar as last laid out for, in this view. */
    private var barEdges: Pair<Int, Int>? = null
    private val location = IntArray(2)

    private val drawer = FloatingMenuDrawer()

    /** The edge of the card that stays next to the bar. */
    private var cardAnchor = 0

    /** To get from there to the height of the new contents. */
    private var heightBefore: Float? = null

    // Of the current drag
    private var startHeight = 0f
    private var tilesScrolled = false
    /** Positive towards the bar. */
    private var releaseVelocity = 0f
    /** The tiles go on by themselves, and draw the card out before they scroll. */
    private var flinging = false

    private val scroller = OverScroller(context)
    private var animator: ValueAnimator? = null
    private var closing = false

    /** The bar moves when the keyboard goes away or the screen turns. */
    private val barWatcher = ViewTreeObserver.OnGlobalLayoutListener { followBar() }

    init {
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, windowInsets ->
            insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            requestLayout()
            windowInsets
        }
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        scrim = findViewById(R.id.menuScrim)
        card = findViewById(R.id.menuCard)
        tiles = findViewById(R.id.menuGrid)
    }

    fun placeAt(bar: View?, position: AddressBarPosition) {
        this.bar = bar
        drawer.atTop = bar != null && position == AddressBarPosition.TOP
        requestLayout()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        bar?.viewTreeObserver?.addOnGlobalLayoutListener(barWatcher)
        // A screen reader only gets to what is on the screen, and does not drag.
        if (context.getSystemService<AccessibilityManager>()?.isTouchExplorationEnabled == true) drawer.expanded = true
        open()
    }

    override fun onDetachedFromWindow() {
        bar?.viewTreeObserver?.removeOnGlobalLayoutListener(barWatcher)
        val running = animator
        // Its end is no longer of interest.
        animator = null
        running?.cancel()
        super.onDetachedFromWindow()
    }

    private fun followBar() {
        if (findBarEdges() != barEdges) requestLayout()
    }

    private fun findBarEdges(): Pair<Int, Int>? {
        val bar = bar?.takeIf { it.isAttachedToWindow } ?: return null
        getLocationOnScreen(location)
        val origin = location[1]
        bar.getLocationOnScreen(location)
        val top = location[1] - origin
        return top to top + bar.height
    }

    private fun space() = FloatingMenuGeometry.space(
        height = measuredHeight,
        insetTop = insets.top,
        insetBottom = insets.bottom,
        barTop = barEdges?.first,
        barBottom = barEdges?.second,
        atTop = drawer.atTop,
        gap = gap,
        margin = margin,
    )

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        scrim.measure(exactly(width), exactly(height))

        barEdges = findBarEdges()
        val part = if (editing) FloatingMenuGeometry.EDITOR_MAX_HEIGHT_RATIO else FloatingMenuGeometry.MENU_MAX_HEIGHT_RATIO
        card.measure(
            exactly(width - insets.left - insets.right - 2 * margin),
            MeasureSpec.makeMeasureSpec((space().height * part).roundToInt(), MeasureSpec.AT_MOST),
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        scrim.layout(0, 0, scrim.measuredWidth, scrim.measuredHeight)
        val space = space()
        val left = insets.left + margin
        val full = card.measuredHeight.toFloat()
        drawer.resize(compact = if (editing) full else FloatingMenuGeometry.COMPACT_HEIGHT_DP * density, full = full)
        val before = heightBefore?.coerceAtMost(full)
        heightBefore = null
        if (before != null) drawer.height = before

        cardAnchor = if (drawer.atTop) space.top else space.bottom
        val height = drawer.height.roundToInt()
        val top = if (drawer.atTop) cardAnchor else cardAnchor - height
        card.layout(left, top, left + card.measuredWidth, top + height)
        showDrawer()
        if (before != null) settle(expanded = false)
        // Only now is the window sure to be in its place.
        if (findBarEdges() != barEdges) post { requestLayout() }
    }

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size.coerceAtLeast(0), MeasureSpec.EXACTLY)

    // Opening, pulling and closing

    private fun open() {
        card.alpha = 0f
        scrim.alpha = 0f
        drawer.pulled = OPEN_FROM_DP * density
        showDrawer()
        settle(drawer.expanded)
    }

    /** Slides the card back to the bar and calls [onClosed]. */
    fun close() {
        if (closing) return
        closing = true
        animate(SLIDE_MS, alpha = 0f, pulled = drawer.pulled + OPEN_FROM_DP * density) { onClosed() }
    }

    /** Slides the card into one of its places. */
    private fun settle(expanded: Boolean) {
        val resized = drawer.height != drawer.heightAt(expanded)
        val way = abs(drawer.height - drawer.heightAt(expanded)) / density
        drawer.expanded = expanded
        val duration = (SLIDE_MS + way * SLIDE_MS_PER_DP).toLong().coerceAtMost(MAX_SLIDE_MS)
        animate(duration, alpha = 1f, pulled = 0f, resized = resized)
    }

    private fun animate(
        duration: Long,
        alpha: Float,
        pulled: Float,
        /** To the height the drawer rests at. If it has that one already, it keeps it whatever that comes to be. */
        resized: Boolean = false,
        onEnd: () -> Unit = {},
    ) {
        animator?.cancel()
        val pulledFrom = drawer.pulled
        val heightFrom = drawer.height
        val offsetFrom = drawer.offset
        val offsetTo = drawer.offsetAt(drawer.expanded)
        val cardFrom = card.alpha
        val scrimFrom = scrim.alpha
        val running = ValueAnimator.ofFloat(0f, 1f).setDuration(duration)
        running.interpolator = DecelerateInterpolator()
        running.addUpdateListener {
            val part = it.animatedValue as Float
            fun between(from: Float, to: Float) = if (part == 1f) to else from + (to - from) * part
            drawer.pulled = between(pulledFrom, pulled)
            if (resized) {
                drawer.height = between(heightFrom, drawer.heightAt(drawer.expanded))
                drawer.offset = between(offsetFrom, offsetTo)
            }
            showDrawer()
            card.alpha = between(cardFrom, alpha)
            scrim.alpha = between(scrimFrom, alpha)
        }
        running.doOnEnd { if (animator === running) onEnd() }
        animator = running
        running.start()
    }

    private fun stopAnimation() {
        val running = animator ?: return
        animator = null
        running.cancel()
        card.alpha = 1f
        scrim.alpha = 1f
    }

    /** Moves the card and its edge without a layout. */
    private fun showDrawer() {
        val height = drawer.height.roundToInt()
        if (drawer.atTop) card.bottom = cardAnchor + height else card.top = cardAnchor - height
        card.translationY = if (drawer.atTop) -drawer.pulled else drawer.pulled
        tiles.translationY = -drawer.offset.roundToInt().toFloat()
    }

    /** On its way out it takes no more touches. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean = closing || super.dispatchTouchEvent(event)

    override fun shouldDelayChildPressedState(): Boolean = false

    /** With a keyboard the focus can go to any tile, so they all have to be seen. */
    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        if (isInTouchMode || editing || closing || drawer.expanded) return
        if (isLaidOut) settle(expanded = true) else drawer.expanded = true
    }

    // Drags on the tiles, which move the card before and after them. A fling only draws it out: it neither
    // shrinks it nor pulls it away.

    /** Of a scroll by [dy], which is against the finger. */
    private fun towardsPage(dy: Int): Int = if (drawer.atTop) -dy else dy

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean =
        axes and ViewCompat.SCROLL_AXIS_VERTICAL != 0 && !closing && !editing

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) {
        stopAnimation()
        startHeight = drawer.height
        flinging = type == ViewCompat.TYPE_NON_TOUCH
        if (!flinging) {
            tilesScrolled = false
            releaseVelocity = 0f
        }
    }

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) {
        val distance = towardsPage(dy)
        if (distance <= 0 || editing) return
        val used = drawer.drawOut(distance.toFloat())
        if (used == 0f) return
        showDrawer()
        consumed[1] = towardsPage(used.roundToInt())
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        type: Int,
        consumed: IntArray,
    ) {
        if (dyConsumed != 0) tilesScrolled = true
        val distance = -towardsPage(dyUnconsumed)
        // The drag may have begun on a tile before a long press on it started the editor.
        if (distance <= 0 || editing) return
        if (type == ViewCompat.TYPE_TOUCH) {
            drawer.pushIn(distance.toFloat())
            consumed[1] += dyUnconsumed
        } else {
            consumed[1] -= towardsPage(drawer.scrollHidden(distance.toFloat()).roundToInt())
        }
        showDrawer()
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        type: Int,
    ) = onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, type, IntArray(2))

    /** True to keep the tiles from flinging, for the card to go on instead. */
    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean {
        if (drawer.pulled == 0f && drawer.height == drawer.full) return false
        val velocity = if (drawer.atTop) velocityY else -velocityY
        val direction = if (velocityY > 0) 1 else -1
        val tilesFollow = when {
            drawer.pulled > 0f -> false
            velocity > 0f -> drawer.hidden > 0f || target.canScrollVertically(direction)
            else -> target.canScrollVertically(direction) && flingDistance(velocity) > drawer.full - drawer.height
        }
        // Scrolling on towards the bar is not meant to close it.
        if (!tilesFollow || velocity < 0f) releaseVelocity = velocity
        return !tilesFollow
    }

    private fun flingDistance(velocity: Float): Int {
        scroller.fling(0, 0, 0, abs(velocity).roundToInt(), 0, 0, 0, Int.MAX_VALUE)
        return scroller.finalY.also { scroller.abortAnimation() }
    }

    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean = false

    override fun onStopNestedScroll(target: View, type: Int) {
        // A fling begins before the drag it comes from ends.
        if (flinging && type == ViewCompat.TYPE_TOUCH) return
        flinging = false
        if (closing || editing) return
        val velocity = releaseVelocity
        releaseVelocity = 0f
        // Touching the card may have stopped it while it was still fading in.
        if (drawer.isResting) return
        when (drawer.release(startHeight, tilesScrolled, velocity, threshold, flingVelocity)) {
            FloatingMenuDrawer.Rest.CLOSED -> close()
            FloatingMenuDrawer.Rest.EXPANDED -> settle(expanded = true)
            FloatingMenuDrawer.Rest.COMPACT -> settle(expanded = false)
        }
    }

    private companion object {
        const val SLIDE_MS = 120L

        /** Longer ways take longer, up to a point. */
        const val SLIDE_MS_PER_DP = 0.5f
        const val MAX_SLIDE_MS = 260L

        /** From how far towards the bar the card comes in, and how far it goes out. */
        const val OPEN_FROM_DP = 16f
    }
}
