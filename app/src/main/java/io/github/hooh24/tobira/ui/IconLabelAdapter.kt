package io.github.hooh24.tobira.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.hooh24.tobira.databinding.ItemContextActionBinding

/** Items with an icon and a label, for a list dialog. */
internal class IconLabelAdapter<T : Any>(
    context: Context,
    items: List<T>,
    @DrawableRes private val icon: (T) -> Int,
    @StringRes private val label: (T) -> Int,
) : ArrayAdapter<T>(context, 0, items) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = convertView?.let(ItemContextActionBinding::bind)
            ?: ItemContextActionBinding.inflate(LayoutInflater.from(context), parent, false).apply {
                // The list handles the taps.
                root.isClickable = false
                root.isFocusable = false
                root.background = null
            }
        val item = getItem(position)!!
        row.icContextAction.setImageResource(icon(item))
        row.txtContextAction.setText(label(item))
        return row.root
    }
}
