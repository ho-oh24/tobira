package io.github.hooh24.tobira.ui

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.widget.ImageView
import androidx.annotation.ColorInt
import io.github.hooh24.tobira.R

/** Shows a tab's icon: the mark of a private one, else its [favicon], else a globe in [globeColor]. */
internal fun ImageView.showTabFavicon(favicon: Bitmap?, isPrivate: Boolean, @ColorInt globeColor: Int) {
    if (isPrivate) {
        setImageResource(R.drawable.ic_private)
        imageTintList = ColorStateList.valueOf(context.getColor(R.color.accent_private))
    } else if (favicon != null && !favicon.isRecycled) {
        imageTintList = null
        setImageBitmap(favicon)
    } else {
        setImageResource(R.drawable.ic_globe)
        imageTintList = ColorStateList.valueOf(globeColor)
    }
}
