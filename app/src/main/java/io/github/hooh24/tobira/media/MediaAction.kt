package io.github.hooh24.tobira.media

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.hooh24.tobira.R

/** The buttons of the media notification (#132). */
enum class MediaAction(val id: String, @StringRes val label: Int, @DrawableRes val icon: Int) {
    REWIND("io.github.hooh24.tobira.media.REWIND", R.string.media_rewind, R.drawable.ic_media_rewind_10),
    PLAY("io.github.hooh24.tobira.media.PLAY", R.string.media_play, R.drawable.ic_media_play),
    PAUSE("io.github.hooh24.tobira.media.PAUSE", R.string.media_pause, R.drawable.ic_media_pause),
    FORWARD("io.github.hooh24.tobira.media.FORWARD", R.string.media_forward, R.drawable.ic_media_forward_10),
    STOP("io.github.hooh24.tobira.media.STOP", R.string.media_stop, R.drawable.ic_close),
    ;

    companion object {
        fun of(id: String?): MediaAction? = entries.firstOrNull { it.id == id }
    }
}
