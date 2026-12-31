package io.github.hooh24.tobira.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.PopupMenu
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.AndroidMimeLookup
import io.github.hooh24.tobira.browser.DownloadFiles
import io.github.hooh24.tobira.browser.DownloadTracker
import io.github.hooh24.tobira.browser.ExternalNavigator
import io.github.hooh24.tobira.databinding.ItemDownloadBinding
import io.github.hooh24.tobira.databinding.SheetDownloadsBinding
import io.github.hooh24.tobira.model.DownloadRecord
import io.github.hooh24.tobira.model.DownloadState
import io.github.hooh24.tobira.pdf.PdfFiles
import io.github.hooh24.tobira.pdf.PdfViewerActivity

/** The download list (#96). */
class DownloadListSheet(private val context: Context) {

    private val tracker by lazy { DownloadTracker.get(context) }
    private val handler = Handler(Looper.getMainLooper())
    private val poll = Runnable { refresh(recheckFiles = false) }

    private var dialog: BottomSheetDialog? = null
    private var binding: SheetDownloadsBinding? = null
    private var windowFocusListener: ViewTreeObserver.OnWindowFocusChangeListener? = null
    private val adapter = DownloadAdapter()

    fun show() {
        dismiss()
        val sheetDialog = BottomSheetDialog(context)
        val sheetBinding = SheetDownloadsBinding.inflate(LayoutInflater.from(context))
        sheetBinding.downloadRecycler.layoutManager = LinearLayoutManager(context)
        sheetBinding.downloadRecycler.adapter = adapter
        // Progress updates every second; rows must neither blink nor lose a tap to them.
        sheetBinding.downloadRecycler.itemAnimator = null
        // Files may have been deleted while another app was in front.
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (focused) refresh(recheckFiles = true)
        }
        sheetBinding.root.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)

        sheetDialog.setContentView(sheetBinding.root)
        sheetDialog.setOnDismissListener { if (dialog === sheetDialog) clear() }
        dialog = sheetDialog
        binding = sheetBinding
        windowFocusListener = focusListener
        adapter.submitList(tracker.records())
        refresh(recheckFiles = true)
        sheetDialog.show()
    }

    fun isShowing(): Boolean = dialog?.isShowing == true

    fun dismiss() {
        dialog?.dismiss()
        clear()
    }

    private fun clear() {
        handler.removeCallbacks(poll)
        val observer = binding?.root?.viewTreeObserver
        val focusListener = windowFocusListener
        if (observer != null && observer.isAlive && focusListener != null) {
            observer.removeOnWindowFocusChangeListener(focusListener)
        }
        windowFocusListener = null
        binding?.downloadRecycler?.adapter = null
        dialog = null
        binding = null
    }

    private fun refresh(recheckFiles: Boolean) {
        handler.removeCallbacks(poll)
        val target = binding ?: return
        tracker.refresh(recheckFiles) { records ->
            if (binding !== target) return@refresh
            target.txtEmptyDownloads.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
            target.downloadRecycler.visibility = if (records.isEmpty()) View.GONE else View.VISIBLE
            adapter.submitList(records)
            handler.removeCallbacks(poll)
            // In the background there is nobody to show progress to; focus restarts this.
            if (records.any { it.state.isActive } && target.root.windowVisibility == View.VISIBLE) {
                handler.postDelayed(poll, POLL_INTERVAL_MS)
            }
        }
    }

    private fun open(record: DownloadRecord) {
        when (record.state) {
            DownloadState.DONE -> if (isPdf(record)) {
                withFile(record) { uri -> PdfViewerActivity.openDownloaded(context, uri) }
            } else {
                openWithOtherApp(record)
            }
            DownloadState.MISSING -> toast(R.string.toast_download_missing)
            DownloadState.FAILED -> toast(R.string.toast_download_failed)
            DownloadState.WAITING, DownloadState.RUNNING -> Unit
        }
    }

    private fun isPdf(record: DownloadRecord) = PdfFiles.isPdf(record.fileName, record.mimeType)

    private fun openWithOtherApp(record: DownloadRecord) = withFile(record) { uri ->
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeTypeOf(record))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!isPdf(record)) {
            context.startActivity(view)
            return@withFile
        }
        // tobira opens PDFs itself, and could even be the default app for them.
        context.startActivity(
            Intent.createChooser(view, null).putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS,
                arrayOf(ComponentName(context, PdfViewerActivity::class.java)),
            ),
        )
    }

    private fun share(record: DownloadRecord) = withFile(record) { uri ->
        val send = Intent(Intent.ACTION_SEND)
            .setType(mimeTypeOf(record))
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(record.fileName, uri)
        context.startActivity(
            Intent.createChooser(send, null)
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, ExternalNavigator.ownShareTargets(context)),
        )
    }

    private fun withFile(record: DownloadRecord, action: (Uri) -> Unit) {
        val uri = tracker.uriFor(record)
        if (uri == null) {
            toast(R.string.toast_download_missing)
            refresh(recheckFiles = true)
            return
        }
        try {
            action(uri)
        } catch (_: ActivityNotFoundException) {
            toast(R.string.toast_no_app_for_file)
        } catch (_: SecurityException) {
            toast(R.string.toast_download_open_failed)
        }
    }

    private fun mimeTypeOf(record: DownloadRecord): String =
        DownloadFiles.typeForOpening(record.fileName, record.mimeType, AndroidMimeLookup)

    private fun showActions(record: DownloadRecord, anchor: View) {
        val popup = PopupMenu(context, anchor, Gravity.END)
        val hasFile = record.state == DownloadState.DONE
        if (hasFile && isPdf(record)) popup.add(R.string.download_open_with) { openWithOtherApp(record) }
        if (hasFile) popup.add(R.string.menu_share) { share(record) }
        popup.add(R.string.download_forget) {
            tracker.forget(record)
            refresh(recheckFiles = false)
        }
        if (hasFile) popup.add(R.string.download_delete_file) { confirmDelete(record) }
        popup.show()
    }

    private fun PopupMenu.add(@StringRes label: Int, action: () -> Unit) {
        menu.add(label).setOnMenuItemClickListener {
            action()
            true
        }
    }

    private fun confirmDelete(record: DownloadRecord) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.download_delete_title)
            .setMessage(record.fileName)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                tracker.deleteFile(record) { deleted ->
                    if (!deleted) toast(R.string.toast_download_delete_failed)
                    refresh(recheckFiles = true)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun cancel(record: DownloadRecord) {
        tracker.cancel(record) { refresh(recheckFiles = false) }
    }

    private fun toast(@StringRes message: Int) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    private fun statusText(record: DownloadRecord): String {
        fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
        return when (record.state) {
            DownloadState.WAITING -> context.getString(R.string.download_waiting)
            DownloadState.RUNNING -> record.percent?.let {
                context.getString(R.string.download_progress, it, size(record.receivedBytes), size(record.totalBytes))
            } ?: context.getString(R.string.download_progress_unknown, size(record.receivedBytes))
            DownloadState.DONE -> if (record.totalBytes >= 0) size(record.totalBytes) else ""
            DownloadState.FAILED -> context.getString(R.string.download_failed)
            DownloadState.MISSING -> context.getString(R.string.download_missing)
        }
    }

    private inner class DownloadAdapter : ListAdapter<DownloadRecord, DownloadAdapter.RowHolder>(DIFF) {

        private val dateFormat = ShortDateTime(context)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder =
            RowHolder(ItemDownloadBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: RowHolder, position: Int) = holder.bind(getItem(position))

        inner class RowHolder(private val binding: ItemDownloadBinding) : RecyclerView.ViewHolder(binding.root) {

            private var record: DownloadRecord? = null

            init {
                binding.root.setOnClickListener { record?.let(::open) }
                binding.btnDownloadAction.setOnClickListener { button ->
                    record?.let { if (it.state.isActive) cancel(it) else showActions(it, button) }
                }
            }

            fun bind(record: DownloadRecord) {
                this.record = record
                val state = record.state
                binding.txtDownloadName.text = record.fileName
                binding.txtDownloadName.setTextColor(
                    context.getColor(if (state == DownloadState.MISSING) R.color.text_muted else R.color.text_primary),
                )
                binding.txtDownloadStatus.text = statusText(record)
                binding.txtDownloadStatus.setTextColor(
                    context.getColor(if (state == DownloadState.FAILED) R.color.state_danger else R.color.text_muted),
                )
                binding.txtDownloadTime.text =
                    if (record.createdAt > 0L) dateFormat.format(record.createdAt) else ""
                binding.btnDownloadAction.setImageResource(
                    if (state.isActive) R.drawable.ic_close else R.drawable.ic_more,
                )
                binding.btnDownloadAction.contentDescription = context.getString(
                    if (state.isActive) R.string.cd_download_cancel else R.string.cd_download_actions,
                )
            }
        }
    }

    private companion object {
        const val POLL_INTERVAL_MS = 1_000L

        val DIFF = object : DiffUtil.ItemCallback<DownloadRecord>() {
            override fun areItemsTheSame(oldItem: DownloadRecord, newItem: DownloadRecord) =
                oldItem.key == newItem.key

            override fun areContentsTheSame(oldItem: DownloadRecord, newItem: DownloadRecord) = oldItem == newItem
        }
    }
}
