package io.github.hooh24.tobira.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import kotlin.reflect.KMutableProperty0

/** One row on a settings page (#131). */
sealed interface SettingItem {
    @get:DrawableRes val icon: Int
    @get:StringRes val label: Int

    /** Opens a page or a dialog; [value] is what is chosen there now. */
    class Link(
        override val icon: Int,
        override val label: Int,
        val value: (() -> String)? = null,
        val onClick: () -> Unit,
    ) : SettingItem

    /** A switch, with an optional explanation. */
    class Toggle(
        override val icon: Int,
        override val label: Int,
        @StringRes val note: Int?,
        val setting: KMutableProperty0<Boolean>,
    ) : SettingItem
}

/** Rows under one heading. */
class SettingGroup(@StringRes val label: Int, val items: List<SettingItem>)
