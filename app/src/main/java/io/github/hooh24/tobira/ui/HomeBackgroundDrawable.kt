package io.github.hooh24.tobira.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.max

/**
 * The new tab page's background picture (#98), cropped to fill the page and darkened by
 * [dimPercent] so that text stays readable.
 */
class HomeBackgroundDrawable(private val picture: Bitmap, private val dimPercent: Int) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()

    /** The keyboard makes the page shorter; keeping the tallest size stops the picture from jumping. */
    private var fullWidth = 0
    private var fullHeight = 0

    override fun draw(canvas: Canvas) {
        val width = bounds.width()
        if (width <= 0 || bounds.height() <= 0) return
        if (width != fullWidth) {
            fullWidth = width
            fullHeight = 0
        }
        fullHeight = max(fullHeight, bounds.height())

        val scale = max(width.toFloat() / picture.width, fullHeight.toFloat() / picture.height)
        val left = bounds.left + (width - picture.width * scale) / 2
        val top = bounds.top + (fullHeight - picture.height * scale) / 2
        target.set(left, top, left + picture.width * scale, top + picture.height * scale)

        val saved = canvas.save()
        canvas.clipRect(bounds)
        canvas.drawBitmap(picture, null, target, paint)
        canvas.drawColor(Color.argb(255 * dimPercent / 100, 0, 0, 0))
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
