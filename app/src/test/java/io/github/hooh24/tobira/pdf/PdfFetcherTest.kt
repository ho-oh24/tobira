package io.github.hooh24.tobira.pdf

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections
import kotlin.concurrent.thread

class PdfFetcherTest {

    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val base = "http://127.0.0.1:${server.localPort}"
    private val requests = Collections.synchronizedList(mutableListOf<List<String>>())
    private val pdf = "%PDF-1.7\n".toByteArray() + ByteArray(200_000) { it.toByte() }

    /** Status line plus headers, and body, by path. */
    private val answers = mutableMapOf<String, Pair<String, ByteArray>>()

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                runCatching {
                    server.accept().use { socket ->
                        val lines = socket.getInputStream().bufferedReader().let { reader ->
                            generateSequence { reader.readLine()?.takeIf { it.isNotEmpty() } }.toList()
                        }
                        requests.add(lines)
                        val (head, body) = answers.getValue(lines.first().split(' ')[1])
                        socket.getOutputStream().run {
                            write("HTTP/1.1 $head\r\nConnection: close\r\n\r\n".toByteArray())
                            write(body)
                            flush()
                        }
                    }
                }
            }
        }
    }

    @After
    fun tearDown() = server.close()

    private fun request(url: String, cookie: String? = null) =
        PdfRequest(url, "TestAgent", "$base/page#part", null, cookie, null)

    private fun fetch(request: PdfRequest, cookieFor: (String) -> String? = { null }): ByteArray =
        ByteArrayOutputStream().also { PdfFetcher(cookieFor).fetch(request, it) { _, _ -> } }.toByteArray()

    @Test
    fun `sends what a download sends`() {
        answers["/a.pdf"] = "200 OK\r\nContent-Length: ${pdf.size}" to pdf
        assertArrayEquals(pdf, fetch(request("$base/a.pdf", "s=1")))
        val headers = requests.single()
        assertTrue("Cookie: s=1" in headers)
        assertTrue("User-Agent: TestAgent" in headers)
        assertTrue("Referer: $base/page" in headers)
    }

    @Test
    fun `looks cookies up again for the address of a redirect`() {
        answers["/a"] = "302 Found\r\nLocation: /b" to ByteArray(0)
        answers["/b"] = "200 OK" to pdf
        assertArrayEquals(pdf, fetch(request("$base/a", "first=1")) { if (it == "$base/b") "second=2" else null })
        assertTrue("Cookie: first=1" in requests[0])
        assertTrue("Cookie: second=2" in requests[1])
        assertFalse("Cookie: first=1" in requests[1])
    }

    @Test
    fun `a private tab without cookies does not get others`() {
        answers["/a.pdf"] = "200 OK" to pdf
        fetch(request("$base/a.pdf", "")) { "normal=1" }
        assertFalse(requests.single().any { it.startsWith("Cookie:") })
    }

    @Test
    fun `reports what went wrong`() {
        answers["/gone"] = "404 Not Found" to ByteArray(0)
        answers["/login"] = "200 OK" to "<html>sign in</html>".toByteArray()
        answers["/cut"] = "200 OK\r\nContent-Length: ${pdf.size + 10}" to pdf
        answers["/loop"] = "302 Found\r\nLocation: /loop" to ByteArray(0)
        answers["/file"] = "302 Found\r\nLocation: file:///etc/hosts" to ByteArray(0)
        assertEquals(404, assertThrows(HttpStatusException::class.java) { fetch(request("$base/gone")) }.status)
        assertThrows(NotPdfException::class.java) { fetch(request("$base/login")) }
        for (path in listOf("cut", "loop", "file")) {
            assertThrows(path, IOException::class.java) { fetch(request("$base/$path")) }
        }
    }

    @Test
    fun `reads data URLs`() {
        val url = "data:application/pdf;base64," + java.util.Base64.getEncoder().encodeToString(pdf)
        assertArrayEquals(pdf, fetch(request(url)))
        assertThrows(IOException::class.java) { fetch(request("data:application/pdf;base64,%%")) }
    }

    @Test
    fun `stops when canceled`() {
        answers["/a.pdf"] = "200 OK" to pdf
        val fetcher = PdfFetcher { null }
        assertThrows(IOException::class.java) {
            fetcher.fetch(request("$base/a.pdf"), ByteArrayOutputStream()) { _, _ -> fetcher.cancel() }
        }
    }
}
