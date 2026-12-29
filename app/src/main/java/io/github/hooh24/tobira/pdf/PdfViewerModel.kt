package io.github.hooh24.tobira.pdf

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import io.github.hooh24.tobira.browser.AndroidMimeLookup
import io.github.hooh24.tobira.browser.DownloadFiles
import io.github.hooh24.tobira.browser.DownloadHelper
import io.github.hooh24.tobira.browser.DownloadTracker
import io.github.hooh24.tobira.browser.PendingDownload
import io.github.hooh24.tobira.browser.PrivateProfiles
import java.io.IOException
import java.util.concurrent.Executors

sealed interface PdfSource {
    data class Web(val request: PdfRequest) : PdfSource
    data class Content(val uri: Uri) : PdfSource
}

sealed interface PdfFailure {
    /** Whether trying again can help. */
    val canRetry: Boolean get() = true

    data object Network : PdfFailure
    data class HttpStatus(val status: Int) : PdfFailure
    data object NotPdf : PdfFailure
    data object Unreadable : PdfFailure
    data object Crashed : PdfFailure
    data object Broken : PdfFailure {
        override val canRetry get() = false
    }
    data object Password : PdfFailure {
        override val canRetry get() = false
    }
}

sealed interface PdfState {
    data class Loading(val received: Long, val total: Long) : PdfState

    /** [sizes] is laid out as in [PdfPageLayout]. */
    class Ready(val sizes: IntArray) : PdfState
    data class Failed(val failure: PdfFailure) : PdfState
}

/** The PDF of one viewer (#116). Main thread only, apart from what runs on [worker]. */
class PdfViewerModel(application: Application) : AndroidViewModel(application) {

    interface Observer {
        /** The state, [title], [canSave] or [canShare] changed. */
        fun onChanged()

        /** [takeShare] has a file, or [failed]. */
        fun onShareDone(failed: Boolean)
        fun onRendererReconnected()
    }

    private val context get() = getApplication<Application>()
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "pdf-load").apply { isDaemon = true }
    }

    var observer: Observer? = null
    var source: PdfSource? = null
        private set
    var state: PdfState = PdfState.Loading(0, -1)
        private set
    var title: String = ""
        private set

    private var file: PdfFile? = null
    private var client: PdfDocumentClient? = null
    private var fetcher: PdfFetcher? = null
    private var saving = false
    private var sharing = false
    private var shareUri: Uri? = null
    private var cleared = false

    /** Also for a PDF that cannot be shown: another app may be able to. */
    val canSave: Boolean get() = file != null && !saving

    val canShare: Boolean get() = file != null && !sharing

    fun open(source: PdfSource) {
        if (this.source != null) return
        this.source = source
        title = (source as? PdfSource.Web)?.request?.fileName.orEmpty()
        load()
    }

    fun retry() {
        if ((state as? PdfState.Failed)?.failure?.canRetry != true) return
        update(PdfState.Loading(0, -1))
        if (file != null) openDocument() else load()
    }

    fun render(area: PdfRenderArea, onDone: (PdfRenderResult) -> Unit) {
        client?.render(area, onDone)
    }

    private fun load() {
        when (val source = checkNotNull(source)) {
            is PdfSource.Web -> loadWeb(source.request)
            is PdfSource.Content -> worker.execute {
                val name = displayName(source.uri)
                onMain {
                    title = name
                    observer?.onChanged()
                }
                finishLoad { PdfFile.open(context, source.uri) }
            }
        }
    }

    private fun loadWeb(request: PdfRequest) {
        val fetcher = PdfFetcher { url -> PrivateProfiles.cookieFor(url, request.privateProfile) }
        this.fetcher = fetcher
        worker.execute {
            finishLoad {
                var reportedAt = 0L
                PdfFile.createTemporary(context) { output ->
                    fetcher.fetch(request, output) { received, total ->
                        val now = System.nanoTime()
                        if (now - reportedAt >= PROGRESS_INTERVAL_NS) {
                            reportedAt = now
                            onMain { update(PdfState.Loading(received, total)) }
                        }
                    }
                }
            }
        }
    }

    private fun finishLoad(load: () -> PdfFile) {
        val loaded = try {
            load()
        } catch (e: Exception) {
            Log.i(TAG, "cannot load: ${e.javaClass.simpleName}")
            val failure = when (e) {
                is HttpStatusException -> PdfFailure.HttpStatus(e.status)
                is NotPdfException -> PdfFailure.NotPdf
                else -> if (source is PdfSource.Web) PdfFailure.Network else PdfFailure.Unreadable
            }
            onMain { update(PdfState.Failed(failure)) }
            return
        }
        context.mainExecutor.execute {
            if (cleared) {
                loaded.close()
            } else {
                file = loaded
                openDocument()
                observer?.onChanged()
            }
        }
    }

    private fun openDocument() {
        val file = file ?: return
        client?.close()
        client = null
        // A handle of its own, as its worker may still be reading when this one is closed.
        val handle = try {
            file.copyHandle()
        } catch (e: IOException) {
            Log.w(TAG, "cannot open", e)
            update(PdfState.Failed(PdfFailure.Unreadable))
            return
        }
        client = PdfDocumentClient(context, handle, documentListener).also { it.open() }
    }

    private val documentListener = object : PdfDocumentClient.Listener {
        override fun onPagesMeasured(sizes: IntArray) = update(PdfState.Ready(sizes))

        override fun onReconnected() {
            observer?.onRendererReconnected()
        }

        override fun onFailed(failure: PdfFailure) {
            client?.close()
            client = null
            update(PdfState.Failed(failure))
        }
    }

    /** Copies the PDF to Downloads; goes on when the viewer is closed meanwhile. */
    fun save() {
        val copy = file?.takeIf { canSave }?.copyHandle() ?: return
        saving = true
        observer?.onChanged()
        // Downloads of private tabs are not listed (#88).
        val listed = (source as? PdfSource.Web)?.request?.privateProfile == null
        val target = DownloadFiles.resolveTarget(
            suggestedName = PdfFiles.withExtension(title),
            mimeTypes = listOf(PdfFiles.MIME_TYPE),
            nowMillis = System.currentTimeMillis(),
            lookup = AndroidMimeLookup,
        )
        worker.execute {
            val tracker = DownloadTracker.get(context)
            val key = if (listed) tracker.startLocal(target) else null
            val saved = runCatching {
                copy.use {
                    val download = PendingDownload.create(context, target)
                    try {
                        it.forEachChunk(download::write)
                        download.publish()
                    } catch (e: Exception) {
                        download.discard()
                        throw e
                    }
                    download.uri
                }
            }
            saved.onSuccess { uri -> key?.let { tracker.finishLocal(it, uri) } }
                .onFailure { key?.let(tracker::failLocal) }
            context.mainExecutor.execute {
                saving = false
                if (saved.isSuccess) DownloadHelper.showSaved(context, target.fileName) else DownloadHelper.showFailed(context)
                observer?.onChanged()
            }
        }
    }

    /** Prepares a copy for the share sheet; [takeShare] then returns it. Not listed anywhere (#88). */
    fun share() {
        val copy = file?.takeIf { canShare }?.copyHandle() ?: return
        val name = title
        sharing = true
        observer?.onChanged()
        worker.execute {
            val staged = runCatching { copy.use { PdfShare.stage(context, it, name) } }
                .onFailure { Log.i(TAG, "cannot share: ${it.javaClass.simpleName}") }
            onMain {
                sharing = false
                shareUri = staged.getOrNull()
                observer?.onChanged()
                observer?.onShareDone(failed = staged.isFailure)
            }
        }
    }

    /** The file to show the share sheet for, once. */
    fun takeShare(): Uri? = shareUri.also { shareUri = null }

    override fun onCleared() {
        cleared = true
        observer = null
        client?.close()
        file?.close()
        fetcher?.let { Thread(it::cancel, "pdf-cancel").start() }
        worker.shutdown()
    }

    private fun update(newState: PdfState) {
        state = newState
        observer?.onChanged()
    }

    private fun onMain(action: () -> Unit) {
        context.mainExecutor.execute { if (!cleared) action() }
    }

    private fun displayName(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()

    private companion object {
        const val PROGRESS_INTERVAL_NS = 100_000_000L
        const val TAG = "PdfViewerModel"
    }
}
