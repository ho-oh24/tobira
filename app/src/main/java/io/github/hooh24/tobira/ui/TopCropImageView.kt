package io.github.hooh24.tobira.ui

import android.content.Context
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView

/** Fits the picture to the view's width and keeps its top, where a page is easiest to recognize. */
class TopCropImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatImageView(context, attrs) {

    private val cropMatrix = Matrix()

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        updateMatrix()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateMatrix()
    }

    private fun updateMatrix() {
        val imageWidth = drawable?.intrinsicWidth ?: return
        if (width <= 0 || imageWidth <= 0) return
        val scale = width.toFloat() / imageWidth
        cropMatrix.setScale(scale, scale)
        imageMatrix = cropMatrix
    }
}
