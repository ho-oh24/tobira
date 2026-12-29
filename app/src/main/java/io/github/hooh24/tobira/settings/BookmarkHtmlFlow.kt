package io.github.hooh24.tobira.settings

import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.backup.SettingsBackupFormat
import io.github.hooh24.tobira.bookmarks.BookmarkHtml
import io.github.hooh24.tobira.storage.BookmarkStore
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

/**
 * Exchanging bookmarks with other browsers as a bookmark file (#89), through the system's file
 * picker. Create it with the activity, as it registers for the picker's results.
 */
class BookmarkHtmlFlow(private val activity: AppCompatActivity) {

    private val createFile =
        activity.registerForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
            if (uri != null) export(uri)
        }

    private val openFile = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) activity.startActivity(Intent(activity, BookmarkImportActivity::class.java).setData(uri))
    }

    fun showChoices() {
        val choices = arrayOf(
            activity.getString(R.string.bookmark_html_import),
            activity.getString(R.string.bookmark_html_export),
        )
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.settings_bookmark_html)
            .setItems(choices) { _, which -> if (which == 0) pickSource() else pickTarget() }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun pickSource() {
        // Any type: not every file app knows what an .html file is.
        runCatching { openFile.launch(arrayOf("*/*")) }
            .onFailure { toast(activity.getString(R.string.toast_bookmark_import_read_failed)) }
    }

    private fun pickTarget() {
        if (BookmarkStore.forContext(activity).getAll().none { SettingsBackupFormat.isWebUrl(it.url) }) {
            toast(activity.getString(R.string.toast_bookmark_export_empty))
            return
        }
        val date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
        runCatching { createFile.launch("tobira-bookmarks-$date.html") }
            .onFailure { toast(activity.getString(R.string.toast_bookmark_export_failed)) }
    }

    private fun export(uri: Uri) {
        // Other browsers cannot open this phone's files, and importing would refuse them.
        // The quick access keeps its order; the others come as in the list.
        val (items, others) = BookmarkStore.forContext(activity).run { pinned() + newestFirst().filterNot { it.pinned } }
            .partition { SettingsBackupFormat.isWebUrl(it.url) }
        val barName = activity.getString(R.string.bookmark_html_bar)
        // The file may be in the cloud, so not on the main thread.
        val resolver = activity.applicationContext.contentResolver
        thread(name = "tobira-bookmarks") {
            val result = runCatching {
                // "wt" also shortens a file that is being replaced.
                val output = resolver.openOutputStream(uri, "wt") ?: throw IOException("no stream")
                output.use { it.write(BookmarkHtml.write(items, barName).toByteArray(Charsets.UTF_8)) }
            }.onFailure { Log.w(TAG, "export failed", it) }
            activity.runOnUiThread {
                toast(
                    when {
                        result.isFailure -> activity.getString(R.string.toast_bookmark_export_failed)
                        others.isEmpty() -> activity.resources.getQuantityString(
                            R.plurals.toast_bookmark_exported, items.size, items.size,
                        )
                        else -> activity.resources.getQuantityString(
                            R.plurals.toast_bookmark_exported_partly, others.size, items.size, others.size,
                        )
                    },
                )
            }
        }
    }

    private fun toast(text: String) =
        Toast.makeText(activity.applicationContext, text, Toast.LENGTH_LONG).show()

    private companion object {
        const val TAG = "BookmarkHtmlFlow"
    }
}
