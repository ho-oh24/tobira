package io.github.hooh24.tobira.backup

import io.github.hooh24.tobira.menu.PieContext
import io.github.hooh24.tobira.menu.SavedPieMenu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SettingsRestorerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private class Killed : Error()

    /** Two settings saved one after the other, like the real ones. */
    private class FakeTarget : SettingsTarget<Pair<Boolean, Int>> {
        var night = true
        var zoom = 100
        var failure: Throwable? = null

        override fun read() = night to zoom

        override fun merge(current: Pair<Boolean, Int>, backup: SettingsBackup) =
            (backup.nightMode ?: current.first) to (backup.textZoom ?: current.second)

        override fun write(state: Pair<Boolean, Int>) {
            night = state.first
            failure?.let {
                failure = null
                throw it
            }
            zoom = state.second
        }
    }

    private val target = FakeTarget()
    private val journal by lazy { File(tempFolder.root, "restore.json") }
    private val restorer by lazy { SettingsRestorer(journal, target) }
    private val text = """{"format":"tobira-settings","version":1,"settings":{"nightMode":false,"textZoom":150}}"""

    @Test
    fun restores() {
        restorer.restore(text)
        assertEquals(false to 150, target.read())
        assertFalse(journal.exists())
    }

    /** Only the pie menus, saved in one step. */
    private class PieMenuTarget : SettingsTarget<Map<PieContext, SavedPieMenu>> {
        var menus = PieContext.entries.associateWith { SavedPieMenu(hidden = setOf("before")) }

        override fun read() = menus

        override fun merge(current: Map<PieContext, SavedPieMenu>, backup: SettingsBackup) =
            current + backup.pieMenus.orEmpty()

        override fun write(state: Map<PieContext, SavedPieMenu>) {
            menus = state
        }
    }

    @Test
    fun restoresPieMenus() {
        val pieTarget = PieMenuTarget()
        val before = pieTarget.menus
        val pieRestorer = SettingsRestorer(journal, pieTarget)

        pieRestorer.restore(text)
        assertEquals("a file from before there were any", before, pieTarget.menus)

        val link = SavedPieMenu(listOf("open_new_tab", "copy_link"), setOf("open_background"))
        pieRestorer.restore(SettingsBackupFormat.encode(SettingsBackup(pieMenus = mapOf(PieContext.LINK to link))).text)
        assertEquals(before + (PieContext.LINK to link), pieTarget.menus)
        assertFalse(journal.exists())
    }

    @Test
    fun brokenOrNewerFileChangesNothing() {
        assertThrows(BackupException.Broken::class.java) { restorer.restore(text.replace("150", "\"150\"")) }
        assertThrows(BackupException.TooNew::class.java) { restorer.restore(text.replace(":1,", ":2,")) }
        assertEquals(true to 100, target.read())
        assertFalse(journal.exists())
    }

    @Test
    fun failedWritePutsTheOldSettingsBack() {
        target.failure = IOException("disk full")
        assertThrows(IOException::class.java) { restorer.restore(text) }
        assertEquals(true to 100, target.read())
        assertFalse(journal.exists())
    }

    @Test
    fun interruptedRestoreIsFinishedOnTheNextStart() {
        target.failure = Killed()
        assertThrows(Killed::class.java) { restorer.restore(text) }
        assertEquals(false to 100, target.read())
        assertTrue(journal.exists())

        SettingsRestorer(journal, target).finishInterrupted()
        assertEquals(false to 150, target.read())
        assertFalse(journal.exists())
    }

    @Test
    fun unreadableJournalIsDropped() {
        journal.writeText(text.take(20))
        restorer.finishInterrupted()
        assertEquals(true to 100, target.read())
        assertFalse(journal.exists())
    }

    @Test
    fun startWithoutAJournalDoesNothing() {
        restorer.finishInterrupted()
        assertEquals(true to 100, target.read())
    }
}
