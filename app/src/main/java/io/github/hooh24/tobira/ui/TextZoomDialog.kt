package io.github.hooh24.tobira.ui

import android.app.Activity
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.TextZoom
import io.github.hooh24.tobira.databinding.DialogTextZoomBinding

/**
 * Text size of web pages (#93), opened from the ≡ menu. Every step applies at once, and the dialog
 * keeps to the bottom without dimming the page, so that the page itself shows the size.
 */
object TextZoomDialog {
    private const val SAMPLE_SP = 16f

    /** Without a page to look at ([hasPage]), a sample text shows the size instead. */
    fun show(activity: Activity, initialPercent: Int, hasPage: Boolean, onChange: (percent: Int) -> Unit) {
        val binding = DialogTextZoomBinding.inflate(activity.layoutInflater)
        binding.txtTextZoomSample.isVisible = !hasPage
        var percent = initialPercent

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.menu_text_zoom)
            .setView(binding.root)
            .setPositiveButton(R.string.action_close, null)
            .setNeutralButton(R.string.text_zoom_reset, null)
            .create()
        dialog.window?.apply {
            setGravity(Gravity.BOTTOM)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
        val reset = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)

        fun render() {
            binding.txtTextZoomValue.text = activity.getString(R.string.text_zoom_percent, percent)
            binding.txtTextZoomSample.setTextSize(TypedValue.COMPLEX_UNIT_SP, SAMPLE_SP * percent / 100)
            for ((button, enabled) in listOf(
                binding.btnTextZoomOut to (percent > TextZoom.MIN),
                binding.btnTextZoomIn to (percent < TextZoom.MAX),
            )) {
                button.isEnabled = enabled
                button.alpha = if (enabled) 1f else 0.35f
            }
            reset.isEnabled = percent != TextZoom.DEFAULT
        }

        fun change(value: Int) {
            percent = value
            render()
            onChange(value)
        }

        binding.btnTextZoomOut.setOnClickListener { change(TextZoom.step(percent, -1)) }
        binding.btnTextZoomIn.setOnClickListener { change(TextZoom.step(percent, +1)) }
        // Set here so that resetting leaves the dialog open.
        reset.setOnClickListener { change(TextZoom.DEFAULT) }
        render()
    }
}
