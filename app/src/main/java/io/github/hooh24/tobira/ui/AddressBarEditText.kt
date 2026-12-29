package io.github.hooh24.tobira.ui

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatEditText

/**
 * Address bar input that lets the owner swap the displayed (formatted) text for the raw URL
 * *before* focus is propagated to the IME.
 *
 * Doing the swap from an OnFocusChangeListener runs after the IME has already started input on
 * this view, so the setText() forces an immediate InputMethodManager.restartInput() round trip
 * (and a second onStartInput in the IME) on every tap. Swapping here, before super, keeps it to a
 * single startInput.
 */
class AddressBarEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.editTextStyle,
) : AppCompatEditText(context, attrs, defStyleAttr) {

    var beforeFocusGained: (() -> Unit)? = null

    /**
     * No spell checking in the address bar (#1). Otherwise every focus opens a SpellCheckerSession
     * (a binder call that may also bind the spell checker service, slowest on first focus) and
     * URLs get underlined. Only TextView's own suggestion features are off: EditorInfo.inputType
     * is unchanged, so the IME's prediction/conversion still works.
     */
    override fun isSuggestionsEnabled(): Boolean = false

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        if (focused) {
            beforeFocusGained?.invoke()
        }
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
    }
}
