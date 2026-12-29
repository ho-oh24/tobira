package io.github.hooh24.tobira.pdf

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.OverScroller
import io.github.hooh24.tobira.R
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Shows the pages of a PDF (#116) in one column, with scrolling and pinch zoom.
 *
 * Only pages on the screen and their neighbours are kept, each as one picture as wide as the view.
 * Zoomed in, a second, sharp picture covers just the part on the screen, so memory use depends on
 * neither the length of the document nor the zoom.
 */
class PdfView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** Draws an area of a page and calls back on the main thread. */
    var renderer: ((PdfRenderArea, (PdfRenderResult) -> Unit) -> Unit)? = null

    /** The page in the middle of the view changed, or their number; the first page is 0. */
    var onPageChanged: ((page: Int, count: Int) -> Unit)? = null

    /** A sharp picture of the area at ([left], [top]) of a page, in pixels at [zoom]. */
    private class Detail(val zoom: Double, val left: Int, val top: Int, val bitmap: Bitmap) {
        fun covers(zoom: Double, area: PdfRenderArea) = this.zoom == zoom &&
            left <= area.left && top <= area.top &&
            left + bitmap.width >= area.left + area.width && top + bitmap.height >= area.top + area.height
    }

    private var sizes = IntArray(0)
    private var layout: PdfPageLayout? = null

    /** Where to go once there is something to scroll. */
    private var pendingAnchor: PdfAnchor? = null

    private var zoom = MIN_ZOOM

    // The view's top left corner in the document, in pixels at the current zoom.
    private var offsetX = 0.0
    private var offsetY = 0.0

    private val bases = HashMap<Int, Bitmap>()
    private val details = HashMap<Int, Detail>()
    private val failedPages = HashSet<Int>()

    /** Counts up when pictures under way become useless. */
    private var generation = 0
    private var rendering = false
    private var reportedPage = -1
    private var reportedCount = -1

    private val density = resources.displayMetrics.density
    private val pageGap = (PAGE_GAP_DP * density).roundToInt()
    private val pageFailedText = context.getString(R.string.pdf_page_failed)
    private val pagePaint = Paint().apply { color = context.getColor(R.color.pdf_page) }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val messagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.pdf_page_message)
        textAlign = Paint.Align.CENTER
        textSize = MESSAGE_TEXT_DP * density
    }
    private val rect = RectF()

    private val scroller = OverScroller(context)
    private var flingX = 0
    private var flingY = 0
    private var zoomAnimator: ValueAnimator? = null

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                stopMoving()
                return layout != null
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoomTo(zoom * detector.scaleFactor, detector.focusX, detector.focusY)
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                // isInProgress is still true here.
                post(::renderNext)
            }
        },
    ).apply { isQuickScaleEnabled = false }

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                stopMoving()
                return true
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                moveBy(distanceX.toDouble(), distanceY.toDouble())
                return true
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                flingX = offsetX.roundToInt()
                flingY = offsetY.roundToInt()
                scroller.fling(
                    flingX, flingY, -velocityX.roundToInt(), -velocityY.roundToInt(),
                    0, maxOffsetX().roundToInt(), 0, maxOffsetY().roundToInt(),
                )
                postInvalidateOnAnimation()
                return true
            }

            // Once the finger is up: onDown comes after onDoubleTap and would stop the animation.
            override fun onDoubleTapEvent(e: MotionEvent): Boolean {
                if (e.actionMasked != MotionEvent.ACTION_UP) return true
                animateZoomTo(if (zoom > MIN_ZOOM * 1.01) MIN_ZOOM else DOUBLE_TAP_ZOOM, e.x, e.y)
                return true
            }
        },
    )

    /** Sets the pages, or their sizes as they become known, without moving what is on the screen. */
    fun setPages(sizes: IntArray) {
        if (sizes.size != this.sizes.size) dropPictures()
        this.sizes = sizes
        relayout()
    }

    fun anchor(): PdfAnchor? = layout?.anchorAt(offsetY / zoom) ?: pendingAnchor

    fun scrollTo(anchor: PdfAnchor) {
        pendingAnchor = anchor
        relayout()
    }

    /** Frees the pictures while nobody looks; [renderNext] brings them back. */
    fun dropPictures() {
        generation++
        rendering = false
        bases.clear()
        details.clear()
        failedPages.clear()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) dropPictures()
        relayout()
    }

    private fun relayout() {
        val anchor = pendingAnchor ?: layout?.anchorAt(offsetY / zoom)
        if (width == 0 || height == 0 || sizes.isEmpty()) return
        val newLayout = PdfPageLayout(width, pageGap, sizes)
        layout = newLayout
        pendingAnchor = null
        if (anchor != null) offsetY = newLayout.offsetOf(anchor) * zoom
        onMoved()
    }

    @Suppress("ClickableViewAccessibility") // Nothing here to click.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        return true
    }

    override fun computeScroll() {
        if (!scroller.computeScrollOffset()) return
        // By difference: the document may grow above while pages are being measured.
        val dx = scroller.currX - flingX
        val dy = scroller.currY - flingY
        flingX = scroller.currX
        flingY = scroller.currY
        moveBy(dx.toDouble(), dy.toDouble())
        postInvalidateOnAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) renderNext()
    }

    override fun onDetachedFromWindow() {
        stopMoving()
        super.onDetachedFromWindow()
    }

    private fun stopMoving() {
        scroller.forceFinished(true)
        zoomAnimator?.cancel()
        zoomAnimator = null
    }

    private fun moveBy(dx: Double, dy: Double) {
        offsetX += dx
        offsetY += dy
        onMoved()
    }

    /** Keeps the point of the document under ([focusX], [focusY]) where it is. */
    private fun zoomTo(newZoom: Double, focusX: Float, focusY: Float) {
        val target = newZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val factor = target / zoom
        val inset = topInset()
        offsetX = (offsetX + focusX) * factor - focusX
        offsetY = (offsetY + focusY - inset) * factor - focusY
        zoom = target
        onMoved()
    }

    private fun animateZoomTo(target: Double, focusX: Float, focusY: Float) {
        stopMoving()
        zoomAnimator = ValueAnimator.ofFloat(zoom.toFloat(), target.toFloat()).apply {
            duration = ZOOM_ANIMATION_MS
            addUpdateListener {
                val end = it.animatedFraction >= 1f
                zoomTo(if (end) target else (it.animatedValue as Float).toDouble(), focusX, focusY)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (zoomAnimator === animation) {
                        zoomAnimator = null
                        renderNext()
                    }
                }
            })
            start()
        }
    }

    private fun maxOffsetX() = (width * zoom - width).coerceAtLeast(0.0)

    private fun maxOffsetY() = ((layout?.totalHeight ?: 0.0) * zoom - height).coerceAtLeast(0.0)

    /** Centres a document shorter than the view. */
    private fun topInset() = ((height - (layout?.totalHeight ?: 0.0) * zoom) / 2).coerceAtLeast(0.0)

    private fun onMoved() {
        offsetX = offsetX.coerceIn(0.0, maxOffsetX())
        offsetY = offsetY.coerceIn(0.0, maxOffsetY())
        val layout = layout ?: return
        val page = layout.pageAt((offsetY + height / 2.0) / zoom)
        if (page != reportedPage || layout.pageCount != reportedCount) {
            reportedPage = page
            reportedCount = layout.pageCount
            // Not right now: this may be a layout pass, which ignores new text elsewhere.
            post { onPageChanged?.invoke(reportedPage, reportedCount) }
        }
        awakenScrollBars()
        invalidate()
        renderNext()
    }

    override fun computeVerticalScrollRange(): Int = ((layout?.totalHeight ?: 0.0) * zoom).roundToInt()
    override fun computeVerticalScrollOffset(): Int = offsetY.roundToInt()
    override fun computeVerticalScrollExtent(): Int = height

    private fun visiblePages(layout: PdfPageLayout): IntRange =
        layout.pagesBetween(offsetY / zoom, (offsetY + height) / zoom)

    /**
     * Asks for the picture needed most, one at a time: what was needed when a fling began is mostly
     * of no use by the time it could be drawn.
     */
    fun renderNext() {
        val layout = layout ?: return
        val renderer = renderer ?: return
        if (!isAttachedToWindow || windowVisibility != VISIBLE) return
        val visible = visiblePages(layout)
        val nearby = visible.first - 1..visible.last + 1
        bases.keys.retainAll { it in nearby }
        details.keys.retainAll { it in visible && needsDetail(layout, it) }
        if (rendering) return

        val pages = visible.filter { it !in failedPages }
        val missing = pages.firstOrNull { it !in bases }
        if (missing != null) {
            request(renderer, baseArea(layout, missing)) { bases[missing] = it }
            return
        }
        // While zooming every picture would be outdated at once.
        if (!scaleDetector.isInProgress && zoomAnimator?.isRunning != true) {
            for (page in pages) {
                if (!needsDetail(layout, page)) continue
                val shown = detailArea(layout, page, margin = 0) ?: continue
                if (details[page]?.covers(zoom, shown) == true) continue
                val area = detailArea(layout, page, margin = height / 4) ?: continue
                val zoomThen = zoom
                request(renderer, area) { details[page] = Detail(zoomThen, area.left, area.top, it) }
                return
            }
        }
        val neighbour = nearby.firstOrNull { it in 0 until layout.pageCount && it !in bases && it !in failedPages }
        if (neighbour != null) request(renderer, baseArea(layout, neighbour)) { bases[neighbour] = it }
    }

    private fun request(
        renderer: (PdfRenderArea, (PdfRenderResult) -> Unit) -> Unit,
        area: PdfRenderArea,
        store: (Bitmap) -> Unit,
    ) {
        rendering = true
        val startedIn = generation
        renderer(area) { result ->
            if (generation != startedIn) return@renderer
            rendering = false
            when (result) {
                is PdfRenderResult.Done -> store(result.bitmap)
                PdfRenderResult.PageFailed -> failedPages.add(area.page)
                // Whoever brings the renderer back calls renderNext().
                PdfRenderResult.Unavailable -> return@renderer
            }
            invalidate()
            renderNext()
        }
    }

    /** Size of a page's picture relative to its size at zoom 1; below 1 for huge or very long pages. */
    private fun baseScale(layout: PdfPageLayout, page: Int): Double {
        val pageHeight = layout.height(page)
        return minOf(
            1.0,
            sqrt(MAX_BASE_PIXELS / (width * pageHeight)),
            min(MAX_BASE_SIDE / width, MAX_BASE_SIDE / pageHeight),
        )
    }

    private fun needsDetail(layout: PdfPageLayout, page: Int) = zoom > baseScale(layout, page) * 1.05

    private fun baseArea(layout: PdfPageLayout, page: Int): PdfRenderArea {
        val scale = baseScale(layout, page)
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (layout.height(page) * scale).roundToInt().coerceAtLeast(1)
        return PdfRenderArea(page, w, h, 0, 0, w, h)
    }

    /** The part of [page] on the screen, plus [margin] above and below; null if there is none. */
    private fun detailArea(layout: PdfPageLayout, page: Int, margin: Int): PdfRenderArea? {
        val pageWidth = (width * zoom).roundToInt()
        val pageHeight = (layout.height(page) * zoom).roundToInt()
        val above = offsetY - layout.top(page) * zoom
        val left = floor(offsetX).toInt().coerceIn(0, pageWidth)
        val right = ceil(offsetX + width).toInt().coerceIn(0, pageWidth)
        val top = floor(above - margin).toInt().coerceIn(0, pageHeight)
        val bottom = ceil(above + height + margin).toInt().coerceIn(0, pageHeight)
        if (right <= left || bottom <= top) return null
        return PdfRenderArea(page, pageWidth, pageHeight, left, top, right - left, bottom - top)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val layout = layout ?: return
        for (page in visiblePages(layout)) {
            val left = -offsetX
            val top = layout.top(page) * zoom - offsetY + topInset()
            setRect(left, top, width * zoom, layout.height(page) * zoom)
            canvas.drawRect(rect, pagePaint)
            bases[page]?.let { canvas.drawBitmap(it, null, rect, bitmapPaint) }
            if (page in failedPages) {
                canvas.drawText(pageFailedText, rect.centerX(), rect.centerY(), messagePaint)
            }
            details[page]?.let {
                val scale = zoom / it.zoom
                setRect(left + it.left * scale, top + it.top * scale, it.bitmap.width * scale, it.bitmap.height * scale)
                canvas.drawBitmap(it.bitmap, null, rect, bitmapPaint)
            }
        }
    }

    private fun setRect(left: Double, top: Double, width: Double, height: Double) =
        rect.set(left.toFloat(), top.toFloat(), (left + width).toFloat(), (top + height).toFloat())

    private companion object {
        const val MIN_ZOOM = 1.0
        const val MAX_ZOOM = 8.0
        const val DOUBLE_TAP_ZOOM = 2.5
        const val ZOOM_ANIMATION_MS = 200L
        const val PAGE_GAP_DP = 8
        const val MESSAGE_TEXT_DP = 14

        /** 24 MB; a page as wide as a phone stays below it. */
        const val MAX_BASE_PIXELS = 6_000_000.0

        /** Larger ones may not fit into a GPU texture. */
        const val MAX_BASE_SIDE = 4096.0
    }
}
