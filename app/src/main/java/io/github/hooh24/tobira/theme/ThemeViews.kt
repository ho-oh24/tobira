package io.github.hooh24.tobira.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.content.res.use
import androidx.core.view.children
import androidx.recyclerview.widget.RecyclerView
import io.github.hooh24.tobira.R

/** A color of the color theme in use (#106), such as [R.attr.themeBar]. */
@ColorInt
fun Context.themeColor(@AttrRes attr: Int): Int =
    obtainStyledAttributes(intArrayOf(attr)).use { it.getColor(0, Color.TRANSPARENT) }

/** Whether the app itself is dark now (#148); its pages have a setting of their own. */
val Context.isDarkUi: Boolean
    get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/** Transparent bars with icons that show on the app's colors. */
fun Context.systemBarStyle(): SystemBarStyle =
    if (isDarkUi) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)

/**
 * Gives this view and those in it the colors of [fresh], the same layout inflated once more after
 * light and dark changed (#148). Views may have moved to another parent if they have an id. The items
 * of lists are left out; see [recreateItems]. Colors set in code have to be set again.
 */
fun View.takeColorsOf(fresh: View) {
    fun visit(view: View, model: View?) {
        // Added in code, such as a web page.
        if (model == null || model.javaClass != view.javaClass) return
        view.takeOwnColorsOf(model)
        if (view !is ViewGroup || view is RecyclerView) return
        view.children.forEachIndexed { index, child ->
            val childModel = if (child.id == View.NO_ID) (model as ViewGroup).getChildAt(index) else fresh.findViewById(child.id)
            visit(child, childModel)
        }
    }
    visit(this, fresh)
}

private fun View.takeOwnColorsOf(model: View) {
    model.background?.let {
        model.background = null
        replaceBackground(it)
    }
    if (this is TextView && model is TextView) {
        setTextColor(model.textColors)
        setHintTextColor(model.hintTextColors)
    }
    if (this is ImageView && model is ImageView) imageTintList = model.imageTintList
}

/** Loads [background] with the current theme, even if the view already shows it in another. */
fun View.reloadBackground(@DrawableRes background: Int) = replaceBackground(context.getDrawable(background))

private fun View.replaceBackground(background: Drawable?) {
    val (left, top, right, bottom) = listOf(paddingLeft, paddingTop, paddingRight, paddingBottom)
    this.background = background
    // An inset drawable brings its own padding.
    setPadding(left, top, right, bottom)
}

/** Creates the item views anew, keeping the scroll position. */
fun RecyclerView.recreateItems() {
    val state = layoutManager?.onSaveInstanceState()
    adapter = adapter
    layoutManager?.onRestoreInstanceState(state)
}

/** Recolors the cursor, the selection and its handles, which a text field loads only once. */
fun EditText.refreshAccent() {
    val accent = context.themeColor(R.attr.themeAccent)
    fun tinted(drawable: Drawable?) = drawable?.mutate()?.apply { setTint(accent) }
    tinted(textCursorDrawable)?.let { setTextCursorDrawable(it) }
    tinted(textSelectHandle)?.let { setTextSelectHandle(it) }
    tinted(textSelectHandleLeft)?.let { setTextSelectHandleLeft(it) }
    tinted(textSelectHandleRight)?.let { setTextSelectHandleRight(it) }
    highlightColor = context.themeColor(android.R.attr.textColorHighlight)
}
