package io.github.hooh24.tobira.pdf

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** A PDF on the web, with what it takes to fetch it the way the page's tab would. */
data class PdfRequest(
    val url: String,
    val userAgent: String?,
    val refererUrl: String?,
    val contentDisposition: String?,
    /** For [url] itself; null to look it up. */
    val cookie: String?,
    /** The WebView profile of a private tab (#88), or null. */
    val privateProfile: String?,
) {
    val fileName: String get() = PdfFiles.fileName(url, contentDisposition)
}

/**
 * Requests on their way to the viewer. They stay in memory instead of going into the intent, which
 * the system keeps and other apps can forge.
 */
object PdfRequests {
    private val pending = ConcurrentHashMap<String, PdfRequest>()

    fun put(request: PdfRequest): String = UUID.randomUUID().toString().also { pending[it] = request }

    fun take(id: String): PdfRequest? = pending.remove(id)
}
