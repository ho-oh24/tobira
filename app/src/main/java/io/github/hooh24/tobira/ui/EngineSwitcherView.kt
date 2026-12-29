package io.github.hooh24.tobira.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import io.github.hooh24.tobira.R

/** What [EngineSwitcherView] draws for an engine: [favicon], or [initial] while there is none. */
class EngineIcon(val label: String, val initial: String, val favicon: Bitmap?)

/**
 * The search engine in use, at the left end of the address bar while editing (#104). Holding it
 * opens the others above and below in an [EnginePicker]; sliding up or down picks one, and lifting
 * the finger switches to it. A tap changes nothing.
 *
 * [AddressBarLayout] feeds it the touches through [onPickEvent], so that the area can reach the
 * screen edge, beyond this view.
 */
class EngineSwitcherView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /**
     * Called as the finger lifts with how many places to go down the list of engines, or up it if
     * negative, wrapping around; the owner answers with [show].
     */
    var onSwitch: (step: Int) -> Unit = {}

    /** The address bar is at the top of the screen (#138), with no room above it. */
    var atTop = false

    private var current: EngineIcon? = null
    private var choices: List<EngineIcon> = emptyList()
    private var index = 0
    private val switchable: Boolean get() = choices.size > 1

    private var painter = EngineIconPainter(context)
    private val picker = EnginePicker(this)

    init {
        contentDescription = context.getString(R.string.cd_search_engine)
    }

    /** Light and dark changed (#148). */
    fun refreshColors() {
        painter = EngineIconPainter(context)
        invalidate()
    }

    /** [current] is number [index] of [choices]; without choices there is nothing to switch to. */
    fun show(current: EngineIcon, choices: List<EngineIcon>, index: Int) {
        if (picker.isShowing) {
            // Only the icons may change under the finger; anything else would pick a wrong engine.
            if (choices.size == this.choices.size && index == this.index) {
                picker.updateChoices(choices)
            } else {
                picker.dismiss()
            }
        }
        this.current = current
        this.choices = choices
        this.index = index
        if (ViewCompat.getStateDescription(this) != current.label) {
            ViewCompat.setStateDescription(this, current.label)
        }
        invalidate()
    }

    fun onPickEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (switchable) picker.show(choices, index, event.rawY, keepOnScreen = atTop)
            MotionEvent.ACTION_MOVE -> picker.moveTo(event.rawY)
            MotionEvent.ACTION_UP -> {
                picker.moveTo(event.rawY)
                val step = picker.dismiss()
                if (step != 0) onSwitch(step)
            }

            // The finger being followed left while another stays down.
            MotionEvent.ACTION_POINTER_UP -> if (event.actionIndex == 0) picker.dismiss()
            MotionEvent.ACTION_CANCEL -> picker.dismiss()
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) picker.dismiss()
    }

    override fun onDetachedFromWindow() {
        picker.dismiss()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        current?.let { painter.draw(canvas, it, width / 2f, height / 2f) }
    }

    /** The same switch for those who cannot swipe on the icon. */
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (!switchable) return
        info.addAction(
            AccessibilityNodeInfo.AccessibilityAction(
                R.id.action_next_search_engine,
                context.getString(R.string.cd_next_search_engine),
            ),
        )
        info.addAction(
            AccessibilityNodeInfo.AccessibilityAction(
                R.id.action_previous_search_engine,
                context.getString(R.string.cd_previous_search_engine),
            ),
        )
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val step = when (action) {
            R.id.action_next_search_engine -> 1
            R.id.action_previous_search_engine -> -1
            else -> return super.performAccessibilityAction(action, arguments)
        }
        if (!switchable) return false
        onSwitch(step)
        return true
    }
}
