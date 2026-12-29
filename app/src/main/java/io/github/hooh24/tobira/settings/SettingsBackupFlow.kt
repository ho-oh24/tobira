package io.github.hooh24.tobira.settings

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.backup.AppSettings
import io.github.hooh24.tobira.backup.BackupException
import io.github.hooh24.tobira.backup.SettingsBackupFormat
import io.github.hooh24.tobira.backup.SettingsRestorer
import io.github.hooh24.tobira.theme.ColorThemes
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

/**
 * Saving the settings to a file and restoring them (#95), through the system's file picker. Create
 * it with the activity, as it registers for the picker's results.
 */
class SettingsBackupFlow(private val activity: AppCompatActivity, private val onRestored: () -> Unit) {

    private val createFile =
        activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) save(uri)
        }

    // Any type: file apps often do not know JSON, and the content is checked anyway.
    private val openFile = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) load(uri)
    }

    fun showChoices() {
        val choices = arrayOf(activity.getString(R.string.backup_export), activity.getString(R.string.backup_import))
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.settings_backup)
            .setItems(choices) { _, which -> if (which == 0) pickTarget() else pickSource() }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun pickTarget() {
        val date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
        runCatching { createFile.launch("tobira-settings-$date.json") }
            .onFailure { toast(R.string.toast_backup_save_failed) }
    }

    private fun pickSource() {
        runCatching { openFile.launch(arrayOf("*/*")) }
            .onFailure { toast(R.string.toast_backup_read_failed) }
    }

    private fun save(uri: Uri) {
        val encoded = runCatching {
            SettingsBackupFormat.encode(AppSettings.toBackup(AppSettings(activity.applicationContext).read()))
        }.getOrElse {
            Log.w(TAG, "encode failed", it)
            toast(R.string.toast_backup_save_failed)
            return
        }
        // The file may be in the cloud, so not on the main thread.
        val resolver = activity.applicationContext.contentResolver
        thread(name = "tobira-backup") {
            val result = runCatching {
                // "wt" also shortens a file that is being replaced.
                val output = resolver.openOutputStream(uri, "wt") ?: throw IOException("no stream")
                output.use { it.write(encoded.text.toByteArray(Charsets.UTF_8)) }
            }.onFailure { Log.w(TAG, "save failed", it) }
            activity.runOnUiThread {
                when {
                    result.isFailure -> toast(R.string.toast_backup_save_failed)
                    encoded.altered > 0 -> toast(
                        activity.resources.getQuantityString(
                            R.plurals.toast_backup_saved_altered, encoded.altered, encoded.altered,
                        ),
                    )
                    else -> toast(R.string.toast_backup_saved)
                }
            }
        }
    }

    private fun load(uri: Uri) {
        val resolver = activity.applicationContext.contentResolver
        thread(name = "tobira-backup") {
            val result = runCatching {
                val input = resolver.openInputStream(uri) ?: throw IOException("no stream")
                input.use { SettingsBackupFormat.read(it) }.also { SettingsBackupFormat.decode(it) }
            }.onFailure { Log.w(TAG, "load failed", it) }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                result.onSuccess { confirmRestore(it) }.onFailure { toast(messageFor(it, R.string.toast_backup_read_failed)) }
            }
        }
    }

    private fun confirmRestore(text: String) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.backup_restore_title)
            .setMessage(R.string.backup_restore_message)
            .setPositiveButton(R.string.action_restore) { _, _ -> restore(text) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    /** The browser below takes the new settings over when it is shown again. */
    private fun restore(text: String) {
        runCatching { SettingsRestorer.forContext(activity).restore(text) }
            .onSuccess {
                toast(R.string.toast_backup_restored)
                onRestored()
                // Once the dialog has closed.
                activity.window.decorView.post { ColorThemes.recreateIfChanged(activity) }
            }
            .onFailure {
                Log.w(TAG, "restore failed", it)
                toast(messageFor(it, R.string.toast_backup_restore_failed))
            }
    }

    @StringRes
    private fun messageFor(error: Throwable, @StringRes other: Int): Int = when (error) {
        is BackupException.TooNew -> R.string.toast_backup_too_new
        is BackupException.Broken -> R.string.toast_backup_broken
        else -> other
    }

    private fun toast(@StringRes text: Int) = toast(activity.getString(text))

    private fun toast(text: String) =
        Toast.makeText(activity.applicationContext, text, Toast.LENGTH_LONG).show()

    private companion object {
        const val TAG = "SettingsBackup"
    }
}
