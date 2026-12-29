package io.github.hooh24.tobira.ui

import android.content.Context
import android.text.format.DateUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Month, day and time for list rows, in the order and clock the user's language uses (#90). */
class ShortDateTime(private val context: Context) {

    /** Fixed, whatever the clock setting. */
    private val japanese by lazy { SimpleDateFormat("M/d HH:mm", Locale.JAPANESE) }

    /** Asks for the language each time: it can change while a list lives on. */
    fun format(millis: Long): String =
        if (Locale.getDefault().language == Locale.JAPANESE.language) {
            japanese.format(Date(millis))
        } else {
            DateUtils.formatDateTime(
                context,
                millis,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NUMERIC_DATE or DateUtils.FORMAT_NO_YEAR or
                    DateUtils.FORMAT_SHOW_TIME,
            )
        }
}
