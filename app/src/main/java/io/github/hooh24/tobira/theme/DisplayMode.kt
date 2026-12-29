package io.github.hooh24.tobira.theme

import androidx.annotation.StringRes
import io.github.hooh24.tobira.R

/** Light or dark (#148), in every [ColorTheme]. [id] is stored, so it must not change. */
enum class DisplayMode(val id: String, @StringRes val label: Int) {
    DARK("dark", R.string.display_mode_dark),
    LIGHT("light", R.string.display_mode_light),
    SYSTEM("system", R.string.display_mode_system),
    ;

    companion object {
        val DEFAULT = DARK

        fun fromId(id: String?): DisplayMode = entries.find { it.id == id } ?: DEFAULT
    }
}
