package io.github.hooh24.tobira.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.core.view.children
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import io.github.hooh24.tobira.R
import kotlin.math.roundToInt

/**
 * The page with the bars around it, which can slide out over the edges of the screen (#138).
 *
 * A page is laid out anew only once for that, as large as it gets without the bars: right before
 * they go, or once they are back. In between, the bars move over it and it moves along with those at
 * the top and the left, all without another layout, so nothing jumps and no gap opens behind them.
 * It takes its new size and its new place in the same layout pass.
 */
class BrowserLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs) {

    /** Taken at the bottom by the navigation bar or the keyboard. A bar down there reaches behind it. */
    var bottomInset = 0
        set(value) {
            if (field == value) return
            field = value
            bottomBar.updatePadding(bottom = value)
            requestLayout()
        }

    /** The progress bar runs along the address bar's side to the page. */
    var progressOnTop = false
        set(value) {
            field = value
            requestLayout()
        }

    /** Nothing but the page, and the find bar if it is open (#163). */
    var immersive = false
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    /** The bars came to rest, and the page has had time to follow. */
    var onSettled: () -> Unit = {}

    /** From when the bars start moving until [onSettled]: the page may scroll because of that. */
    var isSettling = false
        private set

    /** What a page gains in height without the bars. */
    val barsHeight: Int get() = frame.whole.height - frame.betweenBars.height

    private lateinit var page: View
    private lateinit var pageBanners: View
    private lateinit var progress: View
    private lateinit var findBar: View
    private lateinit var topBar: ViewGroup
    private lateinit var bottomBar: ViewGroup
    private lateinit var sideBar: ViewGroup

    private var frame = PageFrame(PaneBounds(0, 0, 0, 0))

    /** The page is to have the size it has without the bars; [placedLarge] once it was laid out so. */
    private var large = false
    private var placedLarge = false

    /** From 0, all bars in place, to 1; [target] is where that is going. */
    private var hidden = 0f
    private var target = 0f
    private var animator: ValueAnimator? = null
    private val settledRunnable = Runnable {
        isSettling = false
        onSettled()
    }
    private val location = IntArray(2)

    override fun onFinishInflate() {
        super.onFinishInflate()
        page = findViewById(R.id.webViewHost)
        pageBanners = findViewById(R.id.bottomBannerStack)
        progress = findViewById(R.id.progressBar)
        findBar = findViewById(R.id.findBar)
        topBar = findViewById(R.id.topBar)
        bottomBar = findViewById(R.id.bottomBar)
        sideBar = findViewById(R.id.sideBar)
    }

    fun hideBars() {
        if (!large) {
            large = true
            requestLayout()
        }
        slideTo(1f)
    }

    /** Without [animate] they are back with the next layout. */
    fun showBars(animate: Boolean = true) {
        if (!large) return
        if (animate && isLaidOut) slideTo(0f) else snapBack()
    }

    private fun slideTo(target: Float) {
        if (target == this.target) return
        this.target = target
        animator?.cancel()
        waitToSettle(SLIDE_MS + SETTLE_MS)
        val sliding = ValueAnimator.ofFloat(hidden, target).setDuration(SLIDE_MS)
        sliding.interpolator = DecelerateInterpolator()
        sliding.addUpdateListener {
            hidden = it.animatedValue as Float
            // Before the page has its new size, moving it would open a gap.
            if (placedLarge) placeBars()
            if (hidden == 0f && target == 0f) snapBack()
        }
        animator = sliding
        sliding.start()
    }

    /** The bars cover the end of the page now, so it can shrink to what it has between them. */
    private fun snapBack() {
        animator?.cancel()
        animator = null
        hidden = 0f
        target = 0f
        large = false
        waitToSettle(SETTLE_MS)
        requestLayout()
    }

    private fun waitToSettle(delayMs: Long) {
        isSettling = true
        removeCallbacks(settledRunnable)
        postDelayed(settledRunnable, delayMs)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        removeCallbacks(settledRunnable)
        isSettling = false
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        val innerWidth = (width - paddingLeft - paddingRight).coerceAtLeast(0)
        val innerHeight = (height - paddingTop - paddingBottom).coerceAtLeast(0)

        val across = exactly(innerWidth)
        val upToAll = MeasureSpec.makeMeasureSpec(innerHeight, MeasureSpec.AT_MOST)
        val none = exactly(0)
        topBar.measure(across, if (immersive) none else upToAll)
        // With no bar down there, the page ends where the inset begins, and so does the find bar.
        if (hasBottomBar()) bottomBar.measure(across, upToAll) else bottomBar.measure(across, none)
        progress.measure(across, if (immersive) none else exactly(progress.layoutParams.height))
        if (!findBar.isGone) findBar.measure(across, exactly(findBar.layoutParams.height))
        sideBar.measure(if (immersive) none else MeasureSpec.makeMeasureSpec(innerWidth, MeasureSpec.AT_MOST), upToAll)

        val end = height - paddingBottom - bottomInset - findBarHeight()
        val sideOnLeft = isSideBarOnLeft()
        frame = PageFrame(
            whole = PaneBounds(paddingLeft, paddingTop, paddingLeft + innerWidth, end.coerceAtLeast(paddingTop)),
            top = topBar.measuredHeight + if (progressOnTop) progress.measuredHeight else 0,
            bottom = bottomContentHeight() + if (progressOnTop) 0 else progress.measuredHeight,
            left = if (sideOnLeft) sideBar.measuredWidth else 0,
            right = if (sideOnLeft) 0 else sideBar.measuredWidth,
        )
        // Only now is it known how much height there is.
        sideBar.measure(exactly(sideBar.measuredWidth), exactly(frame.betweenBars.height))
        val bounds = pageBounds()
        page.measure(exactly(bounds.width), exactly(bounds.height))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val between = frame.betweenBars
        val left = paddingLeft
        val right = left + topBar.measuredWidth
        val bottom = b - t - paddingBottom

        topBar.layout(left, paddingTop, right, paddingTop + topBar.measuredHeight)
        bottomBar.layout(left, bottom - bottomBar.measuredHeight, right, bottom)
        val contentEnd = if (hasBottomBar()) bottomBar.top else bottom - bottomInset
        if (!findBar.isGone) findBar.layout(left, contentEnd - findBarHeight(), right, contentEnd)
        val progressTop = if (progressOnTop) between.top - progress.measuredHeight else between.bottom
        progress.layout(left, progressTop, right, progressTop + progress.measuredHeight)
        val sideLeft = if (isSideBarOnLeft()) left else right - sideBar.measuredWidth
        sideBar.layout(sideLeft, between.top, sideLeft + sideBar.measuredWidth, between.bottom)

        val bounds = pageBounds()
        page.layout(bounds.left, bounds.top, bounds.right, bounds.bottom)
        placedLarge = large
        placeBars()
        // For the clipping in drawChild.
        invalidate()
    }

    private fun pageBounds(): PaneBounds = if (large) frame.whole else frame.betweenBars

    /** Moves everything to where it is with the bars gone as far as they are. */
    private fun placeBars() {
        topBar.translationY = -gone(topBar.height)
        bottomBar.translationY = gone(bottomBar.height)
        sideBar.translationX = gone(sideBar.width) * if (isSideBarOnLeft()) -1 else 1
        // Stays at the edge of the screen, for a page still loading.
        progress.translationY = if (progressOnTop) -gone(topBar.height) else gone(bottomContentHeight())

        page.translationX = if (placedLarge) frame.shiftX(hidden).toFloat() else 0f
        page.translationY = if (placedLarge) frame.shiftY(hidden).toFloat() else 0f
        // Unlike the page's end they are not to disappear below the bar.
        val pageEnd = pageBounds().bottom + page.translationY
        pageBanners.translationY = if (placedLarge) frame.visible(hidden).bottom - pageEnd else 0f
    }

    private fun gone(size: Int): Float = (hidden * size).roundToInt().toFloat()

    /** While it moves, the end of the page may be past the area it has. */
    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child !== page || !placedLarge) return super.drawChild(canvas, child, drawingTime)
        val save = canvas.save()
        val whole = frame.whole
        canvas.clipRect(whole.left, whole.top, whole.right, whole.bottom)
        val more = super.drawChild(canvas, child, drawingTime)
        canvas.restoreToCount(save)
        return more
    }

    /** As in the other layouts that do not scroll. */
    override fun shouldDelayChildPressedState(): Boolean = false

    /** Cuts what the bars cover, or the edge of the screen, off [area], which is in the window. */
    fun clipToShownPage(area: Rect) {
        getLocationInWindow(location)
        val shown = frame.visible(hidden)
        val visible = Rect(shown.left, shown.top, shown.right, shown.bottom)
        visible.offset(location[0], location[1])
        if (!area.intersect(visible)) area.setEmpty()
    }

    /** Below the find bar too, so that it does not end above a strip of nothing. */
    private fun hasBottomBar(): Boolean =
        !immersive && (bottomBar.children.any { it.isVisible } || !findBar.isGone)

    private fun bottomContentHeight(): Int = (bottomBar.measuredHeight - bottomInset).coerceAtLeast(0)

    private fun findBarHeight(): Int = if (findBar.isGone) 0 else findBar.measuredHeight

    private fun isSideBarOnLeft(): Boolean =
        sideBar.children.any { it is TabBarRow && it.position == TabBarPosition.LEFT }

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size.coerceAtLeast(0), MeasureSpec.EXACTLY)

    private companion object {
        const val SLIDE_MS = 180L

        /** For a page to take in its new size, and to scroll because of it. */
        const val SETTLE_MS = 250L
    }
}
