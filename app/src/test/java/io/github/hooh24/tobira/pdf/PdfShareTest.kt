package io.github.hooh24.tobira.pdf

import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfShareTest {

    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `copies go after a day and not before`() {
        val now = 1_800_000_000_000
        fun share(name: String, ageHours: Long): File = temporary.newFolder(name).also {
            File(it, "a.pdf").writeText("%PDF-")
            assertTrue(it.setLastModified(now - TimeUnit.HOURS.toMillis(ageHours)))
        }
        val recent = share("recent", 23)
        val old = share("old", 25)

        PdfShare.deleteOld(temporary.root, now)

        assertTrue(File(recent, "a.pdf").exists())
        assertFalse(old.exists())
    }

    @Test
    fun `nothing shared yet is fine`() {
        PdfShare.deleteOld(File(temporary.root, "missing"), 0)
    }

    @Test
    fun `shared names are safe and end in lowercase pdf`() {
        assertEquals("報告.pdf", PdfFiles.shareName("報告"))
        assertEquals("a.pdf", PdfFiles.shareName("a.PDF"))
        assertEquals("_.._a.pdf", PdfFiles.shareName("/../a.pdf"))
        assertEquals("document.pdf", PdfFiles.shareName(""))
    }

    @Test
    fun `long names are cut between characters to fit the file system`() {
        assertEquals("あ".repeat(66) + ".pdf", PdfFiles.shareName("あ".repeat(100) + ".pdf"))
        assertEquals("😀".repeat(50) + ".pdf", PdfFiles.shareName("😀".repeat(51)))
        assertEquals("a".repeat(200) + ".pdf", PdfFiles.shareName("a".repeat(200) + ".pdf"))
    }
}
