package io.github.hooh24.tobira.browser

import android.content.pm.ActivityInfo
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.hooh24.tobira.R

/** Which way up the browser is, whatever the device's own setting (#163). [id] is saved: never rename it. */
enum class PageOrientation(
    val id: String,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    val requested: Int,
) {
    AUTO("auto", R.string.orientation_auto, R.drawable.ic_orientation_portrait, ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED),
    PORTRAIT(
        "portrait", R.string.orientation_portrait, R.drawable.ic_orientation_portrait,
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
    ),
    LANDSCAPE(
        "landscape", R.string.orientation_landscape, R.drawable.ic_orientation_landscape,
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
    ),
    ;

    companion object {
        fun fromId(id: String?): PageOrientation = entries.firstOrNull { it.id == id } ?: AUTO
    }
}
