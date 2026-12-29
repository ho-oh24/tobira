package io.github.hooh24.tobira.theme

import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import io.github.hooh24.tobira.R

/** Colors of the bars and the accent (#106); [style] holds them. [id] is stored, so it must not change. */
enum class ColorTheme(val id: String, @StringRes val label: Int, @StyleRes val style: Int) {
    GRAY("gray", R.string.color_theme_gray, R.style.Theme_Tobira),
    BLUE("blue", R.string.color_theme_blue, R.style.Theme_Tobira_Tinted_Blue),
    GREEN("green", R.string.color_theme_green, R.style.Theme_Tobira_Tinted_Green),
    BROWN("brown", R.string.color_theme_brown, R.style.Theme_Tobira_Tinted_Brown),
    ROSE("rose", R.string.color_theme_rose, R.style.Theme_Tobira_Tinted_Rose),
    ;

    companion object {
        val DEFAULT = GRAY

        fun fromId(id: String?): ColorTheme = entries.find { it.id == id } ?: DEFAULT
    }
}
