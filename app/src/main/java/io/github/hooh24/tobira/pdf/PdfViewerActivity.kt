package io.github.hooh24.tobira.pdf

import android.content.ComponentCallbacks2
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ActivityPdfViewerBinding
import io.github.hooh24.tobira.settings.SettingsBaseActivity

/**
 * The PDF viewer (#116): for PDFs on the web, in the download list, and from other apps.
 *
 * Exported for the last kind, so nothing in the intent is trusted beyond a content: URI.
 */
class PdfViewerActivity : SettingsBaseActivity() {

    private val model: PdfViewerModel by viewModels()
    private lateinit var binding: ActivityPdfViewerBinding

    /** Already in the Downloads folder. */
    private val isSaved: Boolean get() = intent.getBooleanExtra(EXTRA_SAVED, false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source = model.source ?: sourceOf(intent, savedInstanceState)
        if (source == null) {
            // A private PDF whose process was killed; like its tab, it does not come back.
            finish()
            return
        }
        if (source is PdfSource.Web && source.request.privateProfile != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        binding = ActivityPdfViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(
            binding.root,
            binding.header,
            R.string.pdf_title,
            R.drawable.ic_download,
            R.string.cd_pdf_save,
        ) { model.save() }
        binding.header.btnSettingsSecondAction.apply {
            setImageResource(R.drawable.ic_share)
            contentDescription = getString(R.string.menu_share)
            setOnClickListener { model.share() }
        }
        binding.btnPdfRetry.setOnClickListener { model.retry() }
        binding.pdfView.renderer = model::render
        binding.pdfView.onPageChanged = { page, count ->
            binding.txtPdfPage.text = getString(R.string.pdf_page_number, page + 1, count)
            binding.pdfView.contentDescription = getString(R.string.cd_pdf_page, page + 1, count)
        }
        if (savedInstanceState != null && savedInstanceState.containsKey(STATE_PAGE)) {
            binding.pdfView.scrollTo(
                PdfAnchor(savedInstanceState.getInt(STATE_PAGE), savedInstanceState.getDouble(STATE_FRACTION)),
            )
        }

        model.observer = object : PdfViewerModel.Observer {
            override fun onChanged() = showState()
            override fun onShareDone(failed: Boolean) {
                if (failed) {
                    Toast.makeText(this@PdfViewerActivity, R.string.toast_pdf_share_failed, Toast.LENGTH_SHORT).show()
                } else if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    showShareSheet()
                }
            }
            override fun onRendererReconnected() = binding.pdfView.renderNext()
        }
        model.open(source)
        showState()
    }

    override fun onStart() {
        super.onStart()
        // The copy may have become ready while another app was in front.
        showShareSheet()
    }

    private fun showShareSheet() {
        model.takeShare()?.let { startActivity(PdfShare.chooser(it)) }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && ::binding.isInitialized) binding.pdfView.dropPictures()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!::binding.isInitialized) return
        binding.pdfView.anchor()?.let {
            outState.putInt(STATE_PAGE, it.page)
            outState.putDouble(STATE_FRACTION, it.fraction)
        }
        // The system writes this to disk: nothing private, no cookies, and no data: URL of any size.
        val request = (model.source as? PdfSource.Web)?.request ?: return
        if (request.privateProfile != null || request.url.startsWith("data:", ignoreCase = true)) return
        outState.putStringArray(
            STATE_REQUEST,
            arrayOf(request.url, request.userAgent, request.refererUrl, request.contentDisposition),
        )
    }

    override fun onDestroy() {
        // A new instance may have taken over the model already.
        if (isFinishing) model.observer = null
        super.onDestroy()
    }

    private fun showState() {
        val state = model.state
        val title = model.title.ifBlank { getString(R.string.pdf_title) }
        binding.header.txtSettingsTitle.text = title
        // Keeps its place while hidden, so that the share button does not move under the finger.
        binding.header.btnSettingsAction.visibility = when {
            isSaved -> View.GONE
            model.canSave -> View.VISIBLE
            else -> View.INVISIBLE
        }
        binding.header.btnSettingsSecondAction.isVisible = model.canShare

        binding.pdfView.isVisible = state is PdfState.Ready
        binding.txtPdfPage.isVisible = state is PdfState.Ready
        binding.pdfLoading.isVisible = state is PdfState.Loading
        binding.pdfError.isVisible = state is PdfState.Failed
        // Whatever was being drawn went away with the renderer.
        if (state !is PdfState.Ready) binding.pdfView.dropPictures()
        when (state) {
            is PdfState.Loading -> showProgress(state)
            is PdfState.Ready -> binding.pdfView.setPages(state.sizes)
            is PdfState.Failed -> {
                binding.txtPdfError.text = messageOf(state.failure)
                binding.btnPdfRetry.isVisible = state.failure.canRetry
            }
        }
    }

    private fun showProgress(state: PdfState.Loading) {
        val received = Formatter.formatShortFileSize(this, state.received)
        binding.txtPdfProgress.text = when {
            state.received <= 0 -> getString(R.string.pdf_loading)
            state.total > 0 -> "$received / ${Formatter.formatShortFileSize(this, state.total)}"
            else -> received
        }
    }

    private fun messageOf(failure: PdfFailure): String = when (failure) {
        PdfFailure.Network -> getString(R.string.pdf_error_network)
        is PdfFailure.HttpStatus -> getString(R.string.pdf_error_http, failure.status)
        PdfFailure.NotPdf -> getString(R.string.pdf_error_not_pdf)
        PdfFailure.Unreadable -> getString(R.string.pdf_error_unreadable)
        PdfFailure.Crashed -> getString(R.string.pdf_error_crashed)
        PdfFailure.Broken -> getString(R.string.pdf_error_broken)
        PdfFailure.Password -> getString(R.string.pdf_error_password)
    }

    private fun sourceOf(intent: Intent, savedInstanceState: Bundle?): PdfSource? {
        intent.getStringExtra(EXTRA_REQUEST_ID)?.let { id ->
            val request = PdfRequests.take(id) ?: savedInstanceState?.getStringArray(STATE_REQUEST)?.let {
                PdfRequest(
                    url = it[0] ?: return null,
                    userAgent = it[1],
                    refererUrl = it[2],
                    contentDisposition = it[3],
                    cookie = null,
                    privateProfile = null,
                )
            }
            return request?.let { PdfSource.Web(it) }
        }
        return intent.data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }?.let { PdfSource.Content(it) }
    }

    companion object {
        private const val EXTRA_REQUEST_ID = "io.github.hooh24.tobira.extra.PDF_REQUEST_ID"
        private const val EXTRA_SAVED = "io.github.hooh24.tobira.extra.PDF_SAVED"
        private const val STATE_REQUEST = "request"
        private const val STATE_PAGE = "page"
        private const val STATE_FRACTION = "fraction"

        fun open(context: Context, request: PdfRequest) {
            context.startActivity(
                Intent(context, PdfViewerActivity::class.java).putExtra(EXTRA_REQUEST_ID, PdfRequests.put(request)),
            )
        }

        /** Opens a file from the download list (#96). */
        fun openDownloaded(context: Context, uri: Uri) {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, uri, context, PdfViewerActivity::class.java).putExtra(EXTRA_SAVED, true),
            )
        }
    }
}
