package io.github.hooh24.tobira.browser

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.OutputStream

/**
 * A new file in the public Downloads folder. It stays hidden from other apps until [publish];
 * [discard] removes it again.
 */
class PendingDownload private constructor(
    private val resolver: ContentResolver,
    val uri: Uri,
    private val output: OutputStream,
) {
    fun write(bytes: ByteArray, count: Int = bytes.size) {
        output.write(bytes, 0, count)
    }

    fun publish() {
        output.close()
        val values = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        check(resolver.update(uri, values, null, null) > 0) { "MediaStore update failed" }
    }

    fun discard() {
        runCatching { output.close() }
        runCatching { resolver.delete(uri, null, null) }
    }

    companion object {
        fun create(context: Context, target: DownloadTarget): PendingDownload {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, target.fileName)
                put(MediaStore.Downloads.MIME_TYPE, target.mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore insert failed")
            try {
                val output = resolver.openOutputStream(uri) ?: error("Cannot open output stream")
                return PendingDownload(resolver, uri, output)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        }
    }
}
