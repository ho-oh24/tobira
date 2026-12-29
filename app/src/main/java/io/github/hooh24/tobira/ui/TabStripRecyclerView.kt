package io.github.hooh24.tobira.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.Interpolator
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The horizontal row of tab cards (#103). It darts on after a flick (see [TabStripFling]) and
 * always snaps to rest with a card in the middle (see [TabStripSnap]).
 */
class TabStripRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : RecyclerView(context, attrs) {

    /** Another card is the closest to the middle now, by scrolling. */
    var onCenterChanged: ((position: Int) -> Unit)? = null

    /** A tap next to the cards. */
    var onEmptyTap: (() -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var fling: TabStripFling? = null
    private var flingStartedAt = 0L

    /** Speed (dp/s) the row had when it was last touched, and when that was. */
    private var carried = 0f
    private var touchedAt = 0L

    /** Where the row was when the finger came down; null without one, or once its drag is void. */
    private var touchedOffset: Int? = null

    /** The card the row was on its way to when it was last touched. */
    private var headedFor: Int? = null

    /** Width of a card with its margins. */
    private var cardPitch = 0
    private var cardMargin = 0
    private var center = NO_POSITION

    /** The card the row rests at or is on its way to; null while a finger decides that. */
    private var target: Int? = null

    /** [jumpTo] takes effect with the next layout; until then the cards are where they were. */
    private var jumpPending = false
    private var jumping = false
    private var touching = false
    private var emptyTapPossible = false
    private var downX = 0f
    private var downY = 0f

    /** Leaves just enough room at both ends for the first and the last card to reach the middle. */
    fun fitCards(rowWidth: Int, cardWidth: Int, margin: Int) {
        cardMargin = margin
        cardPitch = cardWidth + 2 * margin
        val room = (rowWidth - cardPitch).coerceAtLeast(0)
        updatePadding(left = room / 2, right = room - room / 2)
    }

    /** Puts the card at [position] in the middle at once. */
    fun jumpTo(position: Int) {
        jumping = true
        stopScroll()
        jumping = false
        jumpPending = true
        touchedOffset = null
        target = position
        center = position
        (layoutManager as LinearLayoutManager).scrollToPositionWithOffset(position, 0)
    }

    /** The card in the middle once the row stands still. */
    fun landingPosition(): Int =
        target ?: scrollOffset()?.let { TabStripSnap.nearest(it, cardPitch, itemCount()) } ?: NO_POSITION

    /** Whether there is a card at this point of the row, or just the narrow gap around one. */
    fun hasCardAt(x: Float, y: Float): Boolean {
        val inRow = y.coerceAtLeast(paddingTop + 1f)
        return findChildViewUnder(x - cardMargin, inRow) != null ||
            findChildViewUnder(x + cardMargin, inRow) != null
    }

    override fun fling(velocityX: Int, velocityY: Int): Boolean {
        if (layoutManager == null || isLayoutSuppressed) return false
        if (abs(velocityX) < minFlingVelocity) return glide(0f)
        val held = AnimationUtils.currentAnimationTimeMillis() - touchedAt
        val velocity = velocityX / density
        return glide(
            velocity = TabStripFling.carryOn(velocity, carried, held),
            headedFor = headedFor.takeIf { TabStripFling.carriesOn(velocity, carried, held) },
        )
    }

    /** Moves on to a card around where [velocity] (dp/s) carries the row, and snaps it into the middle. */
    private fun glide(velocity: Float, headedFor: Int? = null): Boolean {
        val offset = scrollOffset() ?: return false
        val position = TabStripSnap.landing(
            offset = offset,
            velocity = velocity,
            reach = (TabStripFling.reach(velocity) * density).roundToInt(),
            from = touchedOffset ?: offset,
            cardPitch = cardPitch,
            count = itemCount(),
            headedFor = headedFor,
        )
        target = position
        val distance = position * cardPitch - offset
        if (distance == 0) return false

        val move = TabStripFling(velocity, distance / density)
        // Merely falling into place after a slow release counts as still for the next touch.
        val movesOn = velocity != 0f || position != TabStripSnap.nearest(offset, cardPitch, itemCount())
        fling = move.takeIf { movesOn }
        flingStartedAt = AnimationUtils.currentAnimationTimeMillis()
        smoothScrollBy(distance, 0, Interpolator { move.progress(it) }, move.durationMs)
        return true
    }

    /** 0 as well while merely falling into place. */
    private fun currentVelocity(): Float {
        if (scrollState != SCROLL_STATE_SETTLING) return 0f
        return fling?.velocityAt(AnimationUtils.currentAnimationTimeMillis() - flingStartedAt) ?: 0f
    }

    private fun itemCount(): Int = adapter?.itemCount ?: 0

    /** 0 with the first card in the middle; null before the first layout. */
    private fun scrollOffset(): Int? {
        val layout = layoutManager ?: return null
        val card = layout.getChildAt(0) ?: return null
        val position = layout.getPosition(card)
        if (position == NO_POSITION || cardPitch <= 0) return null
        val margin = (card.layoutParams as ViewGroup.MarginLayoutParams).leftMargin
        return position * cardPitch - (layout.getDecoratedLeft(card) - margin - paddingLeft)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        jumpPending = false
    }

    override fun onScrolled(dx: Int, dy: Int) {
        if (jumpPending) return
        val offset = scrollOffset() ?: return
        val nearest = TabStripSnap.nearest(offset, cardPitch, itemCount())
        if (nearest == center) return
        center = nearest
        onCenterChanged?.invoke(nearest)
    }

    override fun onScrollStateChanged(state: Int) {
        when (state) {
            SCROLL_STATE_DRAGGING -> target = null
            SCROLL_STATE_IDLE -> settle()
        }
    }

    private fun settle() {
        if (!touching && !jumping && !jumpPending) glide(0f)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touching = true
                touchedAt = AnimationUtils.currentAnimationTimeMillis()
                carried = currentVelocity()
                headedFor = target
                touchedOffset = scrollOffset()
                downX = event.x
                downY = event.y
                emptyTapPossible = scrollState == SCROLL_STATE_IDLE && !hasCardAt(downX, downY)
            }

            MotionEvent.ACTION_MOVE ->
                if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) emptyTapPossible = false

            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> emptyTapPossible = false
        }
        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touching = false
            // A gesture something else took over was not meant to move the cards.
            if (event.actionMasked == MotionEvent.ACTION_CANCEL) touchedOffset = null
            if (scrollState == SCROLL_STATE_IDLE) settle()
            touchedOffset = null
            if (emptyTapPossible) onEmptyTap?.invoke()
            emptyTapPossible = false
        }
        return handled
    }

    /**
     * A touch on moving cards only stops them. The slow end of a glide already looks still, so there
     * the touch has to work as usual: a tap picks the card, a swipe up or down closes it.
     */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && scrollState == SCROLL_STATE_SETTLING) {
            if (abs(carried) < TabStripTuning.STILL_SPEED_DP) {
                stopScroll()
                target = null
            }
        }
        return super.onInterceptTouchEvent(event)
    }
}
