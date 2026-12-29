package io.github.hooh24.tobira.browser

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintManager
import android.webkit.WebView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

/** Keeps a page as a file (#163): a PDF through the system's print screen, or a web archive. */
object PageSaver {

    /** [listed] is false for a private tab (#88): the file then stays out of the download list. */
    fun ask(activity: Activity, webView: WebView, title: String, listed: Boolean) {
        val choices = arrayOf(activity.getString(R.string.save_page_pdf), activity.getString(R.string.save_page_archive))
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.save_page_title)
            .setItems(choices) { _, which ->
                if (which == 0) print(activity, webView, title) else saveArchive(activity, webView, title, listed)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun print(activity: Activity, webView: WebView, title: String) {
        val manager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        runCatching {
            checkNotNull(manager)
                .print(title, OnWhite(webView, webView.createPrintDocumentAdapter(title)), PrintAttributes.Builder().build())
        }.onFailure { DownloadHelper.showFailed(activity) }
    }

    /**
     * Pages print with dark text, but on the WebView's own background if they have none, which is
     * dark. So that is white until the printing is done.
     */
    private class OnWhite(
        private val webView: WebView,
        private val pages: PrintDocumentAdapter,
    ) : PrintDocumentAdapter() {
        override fun onStart() {
            webView.setBackgroundColor(Color.WHITE)
            pages.onStart()
        }

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: Bundle?,
        ) = pages.onLayout(oldAttributes, newAttributes, cancellationSignal, callback, extras)

        override fun onWrite(
            ranges: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback?,
        ) = pages.onWrite(ranges, destination, cancellationSignal, callback)

        override fun onFinish() {
            pages.onFinish()
            webView.setBackgroundColor(webView.context.getColor(R.color.bg_canvas))
        }
    }

    private fun saveArchive(activity: Activity, webView: WebView, title: String, listed: Boolean) {
        val context = activity.applicationContext
        val copy = File(context.cacheDir, "saved_page_${UUID.randomUUID()}.mht")
        webView.saveWebArchive(copy.path, false) { path ->
            if (path == null) {
                copy.delete()
                DownloadHelper.showFailed(context)
                return@saveWebArchive
            }
            thread(name = "save-page") { publish(context, copy, title, listed) }
        }
    }

    private fun publish(context: Context, copy: File, title: String, listed: Boolean) {
        val target = DownloadFiles.resolveTarget(
            suggestedName = "$title.mht",
            mimeTypes = listOf("multipart/related"),
            nowMillis = System.currentTimeMillis(),
            lookup = AndroidMimeLookup,
        )
        val tracker = DownloadTracker.get(context)
        val recordKey = if (listed) tracker.startLocal(target) else null
        val saved = runCatching {
            recordKey?.let { tracker.describeLocal(it, target, copy.length()) }
            val file = PendingDownload.create(context, target)
            runCatching {
                copy.inputStream().use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        file.write(buffer, read)
                    }
                }
                file.publish()
            }.onFailure { file.discard() }.getOrThrow()
            recordKey?.let { tracker.finishLocal(it, file.uri) }
        }.isSuccess
        copy.delete()
        if (!saved) recordKey?.let(tracker::failLocal)
        context.mainExecutor.execute {
            if (saved) DownloadHelper.showSaved(context, target.fileName) else DownloadHelper.showFailed(context)
        }
    }

    private const val BUFFER_BYTES = 64 * 1024
}
