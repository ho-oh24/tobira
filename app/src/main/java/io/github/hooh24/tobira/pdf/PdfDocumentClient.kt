package io.github.hooh24.tobira.pdf

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import java.util.concurrent.Executors

/** An area of a page scaled to [pageWidth] x [pageHeight] pixels. */
data class PdfRenderArea(
    val page: Int,
    val pageWidth: Int,
    val pageHeight: Int,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

sealed interface PdfRenderResult {
    class Done(val bitmap: Bitmap) : PdfRenderResult

    /** The page itself is broken; asking again will not help. */
    data object PageFailed : PdfRenderResult

    /** The render process is away; [PdfDocumentClient.Listener.onReconnected] follows if it returns. */
    data object Unavailable : PdfRenderResult
}

/**
 * The browser's side of [PdfRenderService]. When the system kills the render process, or a page
 * crashes it, the document is opened again; after [MAX_CRASHES] crashes it is given up.
 *
 * Main thread only; so are all callbacks. Owns [file], which [close] closes once the last call that
 * could be reading it is over.
 */
class PdfDocumentClient(
    private val context: Context,
    private val file: PdfFile,
    private val listener: Listener,
) {
    interface Listener {
        /** Pages are measured bit by bit: [sizes] is laid out as in [PdfPageLayout]. */
        fun onPagesMeasured(sizes: IntArray)
        fun onReconnected()
        fun onFailed(failure: PdfFailure)
    }

    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "pdf-render").apply { isDaemon = true }
    }
    private var closed = false

    // Worker thread only.
    private var document: IPdfDocument? = null
    private var sizes: IntArray? = null
    private var measured = 0
    private var crashes = 0

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (!closed) worker.execute { openDocument(IPdfRenderService.Stub.asInterface(binder)) }
        }

        // The system starts the service again by itself.
        override fun onServiceDisconnected(name: ComponentName) {
            if (!closed) worker.execute { document = null }
        }

        override fun onBindingDied(name: ComponentName) = fail(PdfFailure.Crashed)
    }

    fun open() {
        val bound = context.bindService(
            Intent(context, PdfRenderService::class.java),
            connection,
            Context.BIND_AUTO_CREATE,
        )
        if (!bound) fail(PdfFailure.Crashed)
    }

    fun close() {
        if (closed) return
        closed = true
        worker.execute {
            runCatching { document?.close() }
            document = null
            runCatching { file.close() }
        }
        worker.shutdown()
        runCatching { context.unbindService(connection) }
    }

    fun render(area: PdfRenderArea, onDone: (PdfRenderResult) -> Unit) {
        if (closed) return
        worker.execute {
            val result = callDocument { document ->
                document.render(
                    area.page, area.pageWidth, area.pageHeight, area.left, area.top, area.width, area.height,
                )?.let { PdfRenderResult.Done(it) } ?: PdfRenderResult.PageFailed
            } ?: PdfRenderResult.Unavailable
            onMain { onDone(result) }
        }
    }

    private fun openDocument(service: IPdfRenderService) {
        val status = IntArray(1)
        val opened = try {
            file.duplicate().use { service.open(it, status) }
        } catch (e: Exception) {
            onCallFailed(e)
            return
        }
        if (opened == null) {
            fail(if (status[0] == PdfRenderService.STATUS_PASSWORD) PdfFailure.Password else PdfFailure.Broken)
            return
        }
        document = opened
        if (sizes == null) {
            val pageCount = callDocument { it.pageCount() } ?: return
            if (pageCount !in 0..MAX_PAGES) {
                fail(PdfFailure.Broken)
                return
            }
            sizes = IntArray(pageCount * 2)
        } else {
            onMain { listener.onReconnected() }
        }
        measureNext()
    }

    /** One batch at a time, so that drawing gets its turn in between. */
    private fun measureNext() {
        val sizes = sizes ?: return
        val count = minOf(MEASURE_BATCH, sizes.size / 2 - measured)
        if (count <= 0) return
        val batch = callDocument { it.pageSizes(measured, count) } ?: return
        if (batch.size != count * 2) {
            fail(PdfFailure.Broken)
            return
        }
        batch.copyInto(sizes, measured * 2)
        measured += count
        val snapshot = sizes.copyOf()
        onMain { listener.onPagesMeasured(snapshot) }
        // Refused once closed.
        runCatching { worker.execute(::measureNext) }
    }

    private fun <T> callDocument(call: (IPdfDocument) -> T): T? {
        val current = document ?: return null
        return try {
            call(current)
        } catch (e: Exception) {
            onCallFailed(e)
            null
        }
    }

    private fun onCallFailed(e: Exception) {
        Log.w(TAG, "render process failed", e)
        document = null
        // Anything but a dead process would fail the same way again.
        if (e !is RemoteException || ++crashes >= MAX_CRASHES) fail(PdfFailure.Crashed)
    }

    private fun fail(failure: PdfFailure) = onMain { listener.onFailed(failure) }

    private fun onMain(action: () -> Unit) {
        context.mainExecutor.execute { if (!closed) action() }
    }

    private companion object {
        const val MAX_CRASHES = 2
        const val MEASURE_BATCH = 50
        const val MAX_PAGES = 20_000
        const val TAG = "PdfDocumentClient"
    }
}
