package io.github.hooh24.tobira.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfFilesTest {

    @Test
    fun `a PDF is told by its type whatever its name`() {
        assertTrue(PdfFiles.isPdfResponse("https://a.example/get.php?id=1", null, "application/pdf"))
        assertTrue(PdfFiles.isPdfResponse("https://a.example/get", "attachment", "Application/PDF; charset=x"))
    }

    @Test
    fun `the name decides when the type says nothing`() {
        assertTrue(PdfFiles.isPdfResponse("https://a.example/a.PDF?x=1#page=2", null, "application/octet-stream"))
        assertTrue(PdfFiles.isPdfResponse("https://a.example/get", "attachment; filename=\"a.pdf\"", ""))
        assertFalse(PdfFiles.isPdfResponse("https://a.example/get?file=a.pdf", null, "application/octet-stream"))
        assertFalse(PdfFiles.isPdfResponse("https://a.example/a.pdf", "attachment; filename=a.zip", ""))
        assertFalse(PdfFiles.isPdfResponse("https://a.pdf", null, ""))
    }

    @Test
    fun `another specific type wins over the name`() {
        assertFalse(PdfFiles.isPdfResponse("https://a.example/a.pdf", null, "application/zip"))
    }

    @Test
    fun `names end in pdf and hold no path`() {
        assertEquals("報告 1+1.pdf", PdfFiles.fileName("https://a.example/x/%E5%A0%B1%E5%91%8A%201+1.pdf?a=b", null))
        assertEquals("get.php.pdf", PdfFiles.fileName("https://a.example/get.php", null))
        assertEquals("document.pdf", PdfFiles.fileName("https://a.example/", null))
        assertEquals("document.pdf", PdfFiles.fileName("data:application/pdf;base64,AAAA", null))
        assertEquals("_.._a.pdf", PdfFiles.fileName("https://a.example/", "attachment; filename=\"/../a.pdf\""))
        assertEquals("100%.pdf", PdfFiles.fileName("https://a.example/100%.pdf", null))
    }

    @Test
    fun `the signature may follow some junk`() {
        fun has(text: String) = text.toByteArray().let { PdfFiles.hasSignature(it, it.size) }
        assertTrue(has("%PDF-1.7"))
        assertTrue(has("\n\njunk%PDF-1.7"))
        assertFalse(has("<html>"))
        assertFalse(has("%PDF"))
        assertFalse(has(""))
        assertFalse(has(" ".repeat(PdfFiles.SIGNATURE_RANGE) + "%PDF-1.7"))
    }
}
