package io.github.hooh24.tobira.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.LayoutInflater
import android.widget.ImageView
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ItemContextActionBinding
import io.github.hooh24.tobira.databinding.SheetContextMenuBinding

/** The items of a pie menu as a list, for those who prefer that (#161) and where the pie does not fit. */
class ActionListSheet(private val activity: Activity) {
    private var dialog: BottomSheetDialog? = null

    val isShowing: Boolean get() = dialog?.isShowing == true

    fun show(header: String?, items: List<PieMenu.Item>) {
        dismiss()
        val sheet = BottomSheetDialog(activity)
        val inflater = LayoutInflater.from(activity)
        val binding = SheetContextMenuBinding.inflate(inflater)
        binding.txtContextHeader.text = header
        binding.txtContextHeader.isVisible = header != null
        binding.contextHeaderLine.isVisible = header != null
        for (item in items) {
            val row = ItemContextActionBinding.inflate(inflater, binding.contextRows, true)
            showIcon(row.icContextAction, item.icon)
            row.txtContextAction.text = item.description
            row.root.setOnClickListener {
                sheet.dismiss()
                item.action()
            }
        }
        sheet.setContentView(binding.root)
        // All of it, also with the screen turned sideways.
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.setOnDismissListener { if (dialog === sheet) dialog = null }
        dialog = sheet
        sheet.show()
    }

    private fun showIcon(view: ImageView, icon: PieMenu.Icon) {
        when (icon) {
            is PieMenu.Icon.Symbol -> view.setImageResource(icon.id)
            is PieMenu.Icon.Picture -> {
                view.imageTintList = null
                view.setImageBitmap(icon.bitmap)
            }
            is PieMenu.Icon.Letter -> view.setImageBitmap(draw(icon.text))
        }
    }

    private fun draw(letter: String): Bitmap {
        val size = (20 * activity.resources.displayMetrics.density).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = activity.getColor(R.color.text_secondary)
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            textSize = size * 0.8f
        }
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val baseline = size / 2f - (paint.ascent() + paint.descent()) / 2f
        Canvas(bitmap).drawText(letter, size / 2f, baseline, paint)
        return bitmap
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }
}
