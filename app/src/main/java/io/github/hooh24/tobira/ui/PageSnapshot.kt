package io.github.hooh24.tobira.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.TabThumbnailFormat

/**
 * Pictures a page made of ordinary views, such as the new tab page (#112). Unlike a copy of the
 * screen it needs neither to be shown now nor to have been shown before.
 */
internal object PageSnapshot {

    /**
     * [page] from its top (a list from where it is scrolled to) as it looks in an area of [width] x [height], or null without an area. It
     * may lay [page] out, so do not call this during a layout pass.
     */
    fun draw(page: View, width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        // Hidden views are left out of layout, or keep the one from before they were hidden.
        if (!page.isVisible || page.isLayoutRequested || page.width != width || page.height != height) {
            page.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            page.layout(page.left, page.top, page.left + width, page.top + height)
        }
        val (pictureWidth, pictureHeight) = TabThumbnailFormat.scaledSize(width, height)
        val bitmap = Bitmap.createBitmap(pictureWidth, pictureHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(ContextCompat.getColor(page.context, R.color.bg_canvas))
        canvas.scale(pictureWidth.toFloat() / width, pictureHeight.toFloat() / height)
        // Scrolled, it would draw its background further down.
        val scrolled = page.scrollY
        page.scrollY = 0
        page.draw(canvas)
        page.scrollY = scrolled
        return bitmap
    }
}
