package io.github.hooh24.tobira.ui

import android.app.Activity
import android.text.format.Formatter
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R

/** Asks before pages' downloads start (#145), about one at a time. */
class DownloadConfirmation(private val activity: Activity) {

    private class Request(val fileName: String?, val host: String?, val size: Long, val start: () -> Unit)

    private val waiting = ArrayDeque<Request>()
    private var dialog: AlertDialog? = null

    /** [size] in bytes; 0 or less if the server did not tell. */
    fun ask(fileName: String?, host: String?, size: Long, start: () -> Unit) {
        waiting.add(Request(fileName, host, size, start))
        if (dialog == null) showNext()
    }

    /** Forgets the downloads not yet agreed to. */
    fun dismiss() {
        waiting.clear()
        dialog?.dismiss()
    }

    private fun showNext() {
        val request = waiting.removeFirstOrNull() ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val size = request.size.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(activity, it) }
        val origin = listOfNotNull(request.host, size).joinToString(" · ").ifEmpty { null }
        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.download_confirm_title)
            .setMessage(listOfNotNull(request.fileName, origin).joinToString("\n"))
            .setPositiveButton(R.string.download_confirm_start) { _, _ -> request.start() }
            .setNegativeButton(R.string.action_cancel, null)
            .setOnDismissListener {
                dialog = null
                showNext()
            }
        // A page may start any number of them.
        if (waiting.isNotEmpty()) {
            builder.setNeutralButton(R.string.download_confirm_cancel_all) { _, _ -> waiting.clear() }
        }
        dialog = builder.show()
    }
}
