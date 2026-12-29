package io.github.hooh24.tobira.pdf

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Hands PDFs to other apps (#116). Each share gets a named copy of its own: the viewer's file has
 * no name, and a grant from another app cannot be passed on.
 *
 * Nothing tells when the receiving app has read the copy, so it stays for [MAX_AGE_MS] and is
 * removed at a later share or start of tobira.
 */
object PdfShare {
    /** The only PDF folder in file_paths.xml. */
    private const val DIR = "shared_pdf"
    private val MAX_AGE_MS = TimeUnit.DAYS.toMillis(1)

    /** Copies [file] to where other apps can be let in. Blocking. */
    fun stage(context: Context, file: PdfFile, fileName: String): Uri {
        deleteOld(context)
        val folder = File(root(context), UUID.randomUUID().toString())
        try {
            if (!folder.mkdirs()) throw IOException("cannot create folder")
            val copy = File(folder, PdfFiles.shareName(fileName))
            copy.outputStream().use { output ->
                file.forEachChunk { bytes, count -> output.write(bytes, 0, count) }
            }
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
        } catch (e: Exception) {
            folder.deleteRecursively()
            throw e
        }
    }

    /** Lets only the app picked in the share sheet read [uri]. */
    fun chooser(uri: Uri): Intent {
        val send = Intent(Intent.ACTION_SEND)
            .setType(PdfFiles.MIME_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        return Intent.createChooser(send, null)
    }

    /** Blocking. */
    fun deleteOld(context: Context) = deleteOld(root(context), System.currentTimeMillis())

    internal fun deleteOld(root: File, nowMillis: Long) {
        root.listFiles()?.forEach { folder ->
            if (folder.lastModified() < nowMillis - MAX_AGE_MS) folder.deleteRecursively()
        }
    }

    private fun root(context: Context) = File(context.cacheDir, DIR)
}
