package io.github.hooh24.tobira.browser

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFilesTest {
    private val lookup = object : MimeLookup {
        private val types = mapOf(
            "csv" to "text/csv",
            "txt" to "text/plain",
            "png" to "image/png",
            "bin" to "application/octet-stream",
        )

        override fun extensionFor(mimeType: String): String? =
            types.entries.firstOrNull { it.value == mimeType }?.key

        override fun mimeTypeFor(extension: String): String? = types[extension]
    }

    private fun resolve(name: String?, vararg mimeTypes: String?): DownloadTarget =
        DownloadFiles.resolveTarget(name, mimeTypes.toList(), 42L, lookup)

    @Test
    fun sanitizesFileNames() {
        assertEquals("a_b_c_.txt", DownloadFiles.sanitizeFileName("a/b\\c?.txt"))
        assertEquals("a_b_gpj.exe", DownloadFiles.sanitizeFileName("a\nb\u202Egpj.exe"))
        assertEquals("download_42", DownloadFiles.sanitizeFileName(" ", 42L))
    }

    @Test
    fun readsContentDisposition() {
        fun name(header: String?) = DownloadFiles.fileNameFromContentDisposition(header)
        assertEquals("a b.csv", name("attachment; filename=\"a b.csv\""))
        assertEquals("a;\"b\".csv", name("attachment; filename=\"a;\\\"b\\\".csv\""))
        assertEquals("a.csv", name("attachment; filename=a.csv; size=3"))
        assertEquals("表.csv", name("attachment; filename=\"x.csv\"; filename*=UTF-8''%E8%A1%A8.csv"))
        assertEquals("x.csv", name("attachment; filename*=nope''y.csv; filename=x.csv"))
        assertNull(name("attachment"))
        assertNull(name("attachment; filename=\"\""))
        assertNull(name(""))
        assertNull(name(null))
    }

    @Test
    fun keepsTheSuggestedExtension() {
        assertEquals(DownloadTarget("data.csv", "text/csv"), resolve("data.csv", "text/plain"))
        assertEquals(DownloadTarget("Photo.PNG", "image/png"), resolve("Photo.PNG", "image/png"))
        assertEquals(DownloadTarget("a.xyz", "application/octet-stream"), resolve("a.xyz", "text/plain"))
    }

    @Test
    fun addsAMissingExtensionFromTheType() {
        assertEquals(DownloadTarget("表.csv", "text/csv"), resolve("表", "text/csv;charset=utf-8"))
        assertEquals("report 2026.12.csv", resolve("report 2026.12", "text/csv").fileName)
        assertEquals(DownloadTarget("LICENSE", "application/octet-stream"), resolve("LICENSE", ""))
    }

    @Test
    fun usesTheFirstSpecificType() {
        assertEquals("tobira_42.png", resolve(null, "", "application/octet-stream", "IMAGE/PNG").fileName)
        assertEquals("tobira_42.png", resolve(null, null, "junk", "image/png", "text/csv").fileName)
        assertEquals(DownloadTarget("tobira_42.bin", "application/octet-stream"), resolve(null, "application/x-unknown"))
        assertEquals("tobira_42.txt", resolve(" ", "text/plain").fileName)
    }

    @Test
    fun suggestedNamesCannotLeaveTheFolderOrHide() {
        assertEquals("_.._etc_a.txt", resolve("../../etc/a.txt").fileName)
        assertEquals("hidden.txt", resolve(".hidden.txt").fileName)
        assertEquals("tobira_42.txt", resolve("..", "text/plain").fileName)
    }

    @Test
    fun shortensLongNamesButKeepsTheExtension() {
        val ascii = resolve("a".repeat(500) + ".csv").fileName
        assertEquals("a".repeat(200) + ".csv", ascii)
        val emoji = resolve("a" + "😀".repeat(200) + ".csv").fileName
        assertTrue(emoji.toByteArray().size <= 204)
        assertTrue(emoji.endsWith("😀.csv"))
        assertFalse(emoji.contains('?'))
    }

    @Test
    fun parsesBase64DataUrls() {
        val data = DownloadFiles.parseDataUrl("data:image/png;base64,AP/+")
        assertEquals("image/png", data.mimeType)
        assertArrayEquals(byteArrayOf(0, -1, -2), data.bytes)
        // Escaped, wrapped and unpadded payloads all occur in practice.
        assertArrayEquals(byteArrayOf(0, -1, -2), DownloadFiles.parseDataUrl("DATA:;BASE64,AP%2F%2B").bytes)
        assertArrayEquals("ab".toByteArray(), DownloadFiles.parseDataUrl("data:;base64,YW%0AI=").bytes)
        assertArrayEquals("ab".toByteArray(), DownloadFiles.parseDataUrl("data:;base64,YWI").bytes)
    }

    @Test
    fun parsesPlainDataUrls() {
        val data = DownloadFiles.parseDataUrl("data:text/csv;charset=utf-8,a%2Cb,1+1,100%,%E8%A1%A8表")
        assertEquals("text/csv", data.mimeType)
        assertEquals("a,b,1+1,100%,表表", String(data.bytes, Charsets.UTF_8))
        assertArrayEquals(byteArrayOf(-1, 0), DownloadFiles.parseDataUrl("data:,%FF%00").bytes)
        assertNull(DownloadFiles.parseDataUrl("data:,").mimeType)
    }

    @Test
    fun refusesMalformedDataUrls() {
        for (url in listOf("https://example.com/,", "data:text/plain", "data:;base64,@@@@", "data:;base64,A")) {
            assertThrows(url, IllegalArgumentException::class.java) { DownloadFiles.parseDataUrl(url) }
        }
    }

    @Test
    fun genericTypeIsReplacedByTheOneTheNameSuggests() {
        val table = object : MimeLookup {
            override fun extensionFor(mimeType: String): String? = null
            override fun mimeTypeFor(extension: String) = if (extension == "pdf") "application/pdf" else null
        }
        fun type(name: String, mimeType: String) = DownloadFiles.typeForOpening(name, mimeType, table)
        assertEquals("application/pdf", type("a.PDF", "application/octet-stream"))
        assertEquals("application/pdf", type("a.pdf", ""))
        assertEquals("text/plain", type("a.pdf", "text/plain; charset=utf-8"))
        assertEquals("application/octet-stream", type("a", ""))
    }
}
