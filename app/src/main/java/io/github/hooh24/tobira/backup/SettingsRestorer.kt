package io.github.hooh24.tobira.backup

import android.content.Context
import io.github.hooh24.tobira.storage.writeAtomically
import java.io.File

/** Where the settings live. [S] holds all of them exactly as stored. */
interface SettingsTarget<S> {
    fun read(): S

    /** [current] with the settings of [backup] put in. */
    fun merge(current: S, backup: SettingsBackup): S

    /** Throws if anything could not be saved; part of it may be saved then. */
    fun write(state: S)
}

/**
 * Restores a backup all or nothing (#95). The settings are spread over several files, so the backup
 * is first copied to [journal]: a failed write puts the old settings back, and if the app is killed
 * half way, [finishInterrupted] completes the restore on the next start.
 */
class SettingsRestorer<S>(private val journal: File, private val target: SettingsTarget<S>) {

    /** Throws, with the settings as they were, if [text] is unusable or cannot be saved. */
    fun restore(text: String) {
        val backup = SettingsBackupFormat.decode(text)
        val before = target.read()
        val after = target.merge(before, backup)
        writeAtomically(journal, text)
        try {
            target.write(after)
        } catch (e: Exception) {
            // Should this fail too, the journal stays: a finished restore beats a mixture.
            target.write(before)
            deleteJournal()
            throw e
        }
        deleteJournal()
    }

    /** Call at startup. If it throws because of a failed write, the next start tries again. */
    fun finishInterrupted() {
        if (!journal.exists()) return
        val backup = try {
            SettingsBackupFormat.decode(journal.readText(Charsets.UTF_8))
        } catch (e: BackupException) {
            // Cut off while being written, so nothing had been changed yet.
            deleteJournal()
            return
        }
        target.write(target.merge(target.read(), backup))
        deleteJournal()
    }

    /** A leftover journal would undo later changes on every start. */
    private fun deleteJournal() {
        if (!journal.delete() && journal.exists()) journal.writeText("")
    }

    companion object {
        fun forContext(context: Context): SettingsRestorer<*> = SettingsRestorer(
            File(context.noBackupFilesDir, "settings_restore.json"),
            AppSettings(context.applicationContext),
        )
    }
}
