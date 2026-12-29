package io.github.hooh24.tobira.pdf

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.OutputStream
import java.nio.ByteBuffer

/** An open PDF. Reads never move the file position, which all duplicates of the descriptor share. */
class PdfFile private constructor(private val descriptor: ParcelFileDescriptor) : Closeable {

    fun duplicate(): ParcelFileDescriptor = descriptor.dup()

    /** Another handle to the same file, to be closed on its own. */
    fun copyHandle(): PdfFile = PdfFile(duplicate())

    fun forEachChunk(action: (bytes: ByteArray, count: Int) -> Unit) {
        val buffer = ByteArray(BUFFER_BYTES)
        ParcelFileDescriptor.AutoCloseInputStream(descriptor.dup()).use { stream ->
            val channel = stream.channel
            var position = 0L
            while (true) {
                val read = channel.read(ByteBuffer.wrap(buffer), position)
                if (read <= 0) break
                action(buffer, read)
                position += read
            }
        }
    }

    override fun close() = descriptor.close()

    companion object {
        private const val BUFFER_BYTES = 64 * 1024

        /**
         * A file filled by [write]. It loses its name before the first byte is written, so the
         * system frees it with the last handle, even when tobira is killed: a private tab's PDF
         * (#88) leaves nothing behind.
         */
        fun createTemporary(context: Context, write: (OutputStream) -> Unit): PdfFile {
            val file = File.createTempFile("view", ".pdf", context.cacheDir)
            var output: ParcelFileDescriptor? = null
            val input: ParcelFileDescriptor
            try {
                output = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_WRITE_ONLY)
                input = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } catch (e: Throwable) {
                output?.close()
                throw e
            } finally {
                file.delete()
            }
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(output).use(write)
            } catch (e: Throwable) {
                input.close()
                throw e
            }
            return PdfFile(input)
        }

        /** Opens [uri] in place, or a copy if its app only offers a stream. */
        fun open(context: Context, uri: Uri): PdfFile {
            val resolver = context.contentResolver
            val descriptor = resolver.openFileDescriptor(uri, "r") ?: throw FileNotFoundException(uri.toString())
            if (isSeekable(descriptor)) return PdfFile(descriptor)
            return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { stream ->
                createTemporary(context) { output -> stream.copyTo(output, BUFFER_BYTES) }
            }
        }

        private fun isSeekable(descriptor: ParcelFileDescriptor): Boolean = try {
            Os.lseek(descriptor.fileDescriptor, 0, OsConstants.SEEK_SET)
            descriptor.statSize > 0
        } catch (_: ErrnoException) {
            false
        }
    }
}
