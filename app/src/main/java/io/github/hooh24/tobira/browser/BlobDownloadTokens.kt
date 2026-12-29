package io.github.hooh24.tobira.browser

import java.util.UUID

/** A blob: download WebView reported, with what it said about the file. */
data class BlobDownloadRequest(
    val blobUrl: String,
    val contentDisposition: String?,
    val mimeType: String?,
)

/**
 * One-time permissions to save a blob (#92). Every page can call the script bridge, so it only acts
 * on a token issued for a download that WebView itself reported. Not thread-safe; the owner locks.
 */
class BlobDownloadTokens(
    private val ttlMillis: Long = TTL_MS,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000 },
    private val newToken: () -> String = { UUID.randomUUID().toString() },
) {
    sealed interface Result {
        data class Accepted(val request: BlobDownloadRequest) : Result

        /** The token was real but expired or meant for another URL; it is used up now. */
        data object Rejected : Result

        /** Never issued, or already used. */
        data object Unknown : Result
    }

    private class Entry(val request: BlobDownloadRequest, val issuedAt: Long)

    private val entries = HashMap<String, Entry>()

    fun issue(request: BlobDownloadRequest): String {
        val token = newToken()
        entries[token] = Entry(request, nowMillis())
        return token
    }

    fun consume(token: String?, blobUrl: String?): Result {
        val entry = token?.let { entries.remove(it) } ?: return Result.Unknown
        val expired = nowMillis() - entry.issuedAt >= ttlMillis
        return if (expired || entry.request.blobUrl != blobUrl) {
            Result.Rejected
        } else {
            Result.Accepted(entry.request)
        }
    }

    /** Withdraws an unused token. False if there was none. */
    fun discard(token: String?): Boolean = token?.let { entries.remove(it) } != null

    /** Withdraws every unused token. False if there were none. */
    fun discardAll(): Boolean {
        val hadEntries = entries.isNotEmpty()
        entries.clear()
        return hadEntries
    }

    companion object {
        const val TTL_MS = 60_000L
    }
}
