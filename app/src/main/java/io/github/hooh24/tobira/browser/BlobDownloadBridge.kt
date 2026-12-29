package io.github.hooh24.tobira.browser

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject
import java.util.UUID

/**
 * Saves blob: URLs (#92). Only the page that made one can read it, so a script there reads the blob
 * and hands it over in chunks, which keeps large files out of memory.
 *
 * The script methods are reachable from every page and frame in the WebView. [begin] therefore
 * needs a one-time token from [download], and the rest need the transfer id that [begin] returned.
 * Script methods run on WebView's bridge thread and everything else on the UI thread, hence the lock.
 */
class BlobDownloadBridge(private val webView: WebView) {

    private class Transfer(
        val file: PendingDownload,
        val fileName: String,
        val size: Long,
        val timeout: Runnable,
    ) {
        var written = 0L
    }

    private val context = webView.context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val tokens = BlobDownloadTokens()
    private val transfers = HashMap<String, Transfer>()
    private val tracker by lazy { DownloadTracker.get(context) }

    /** Key in the download list (#96) of each unfinished download, by token or transfer id. */
    private val recordKeys = HashMap<String, String>()

    @Synchronized
    fun download(blobUrl: String, contentDisposition: String? = null, mimeType: String? = null) {
        val token = tokens.issue(BlobDownloadRequest(blobUrl, contentDisposition, mimeType))
        // The final name is known in begin().
        val target = DownloadFiles.resolveTarget(
            suggestedName = DownloadFiles.fileNameFromContentDisposition(contentDisposition),
            mimeTypes = listOf(mimeType),
            nowMillis = System.currentTimeMillis(),
            lookup = AndroidMimeLookup,
        )
        // Downloads of private tabs are not listed (#88).
        if (PrivateProfiles.of(webView) == null) recordKeys[token] = tracker.startLocal(target, ::cancel)
        // The page may go away or never answer.
        handler.postDelayed({ fail(token) }, BlobDownloadTokens.TTL_MS)
        webView.evaluateJavascript(buildScript(token, blobUrl), null)
    }

    /** Drops unfinished downloads; the WebView is about to be destroyed. */
    @Synchronized
    fun dispose() {
        handler.removeCallbacksAndMessages(null)
        val hadTokens = tokens.discardAll()
        val hadTransfers = transfers.isNotEmpty()
        transfers.values.forEach { it.file.discard() }
        transfers.clear()
        recordKeys.values.forEach(tracker::failLocal)
        recordKeys.clear()
        if (hadTokens || hadTransfers) notifyFailed()
    }

    /** Stops a download at the user's request. False if it is over already. */
    @Synchronized
    private fun cancel(recordKey: String): Boolean {
        val id = recordKeys.entries.firstOrNull { it.value == recordKey }?.key ?: return false
        recordKeys.remove(id)
        tokens.discard(id)
        transfers.remove(id)?.let {
            handler.removeCallbacks(it.timeout)
            it.file.discard()
        }
        return true
    }

    /** Uses up [token] and opens the file. Returns the id for the other calls, or null if refused. */
    @JavascriptInterface
    @Synchronized
    fun begin(token: String?, blobUrl: String?, blobType: String?, linkName: String?, size: Long): String? {
        val request = when (val result = tokens.consume(token, blobUrl)) {
            is BlobDownloadTokens.Result.Accepted -> result.request
            BlobDownloadTokens.Result.Rejected -> {
                recordFailed(token)
                notifyFailed()
                return null
            }
            // Not a download of ours: a page must not be able to raise toasts at will.
            BlobDownloadTokens.Result.Unknown -> return null
        }
        if (size !in 0..MAX_BYTES) {
            recordFailed(token)
            notifyFailed()
            return null
        }
        val target = DownloadFiles.resolveTarget(
            suggestedName = DownloadFiles.fileNameFromContentDisposition(request.contentDisposition) ?: linkName,
            mimeTypes = listOf(blobType, request.mimeType),
            nowMillis = System.currentTimeMillis(),
            lookup = AndroidMimeLookup,
        )
        val recordKey = recordKeys[token]
        recordKey?.let { tracker.describeLocal(it, target, size) }
        val file = runCatching { PendingDownload.create(context, target) }.getOrElse {
            recordFailed(token)
            notifyFailed()
            return null
        }
        val id = UUID.randomUUID().toString()
        val transfer = Transfer(file, target.fileName, size, Runnable { fail(id) })
        transfers[id] = transfer
        recordKeys.remove(token)
        if (recordKey != null) recordKeys[id] = recordKey
        handler.postDelayed(transfer.timeout, IDLE_TIMEOUT_MS)
        return id
    }

    /** Returns false when the transfer is over and the script should stop. */
    @JavascriptInterface
    @Synchronized
    fun append(id: String?, base64: String?): Boolean {
        if (id == null) return false
        val transfer = transfers[id] ?: return false
        val written = runCatching {
            val bytes = DownloadFiles.decodeBase64(base64.orEmpty())
            // The page may send more than it announced.
            check(transfer.written + bytes.size <= transfer.size) { "Blob larger than announced" }
            transfer.file.write(bytes)
            transfer.written += bytes.size
        }.isSuccess
        if (!written) {
            fail(id)
            return false
        }
        recordKeys[id]?.let { tracker.progressLocal(it, transfer.written) }
        handler.removeCallbacks(transfer.timeout)
        handler.postDelayed(transfer.timeout, IDLE_TIMEOUT_MS)
        return true
    }

    @JavascriptInterface
    @Synchronized
    fun finish(id: String?) {
        if (id == null) return
        val transfer = transfers[id] ?: return
        val published = transfer.written == transfer.size &&
            runCatching { transfer.file.publish() }.isSuccess
        if (!published) {
            fail(id)
            return
        }
        transfers.remove(id)
        recordKeys.remove(id)?.let { tracker.finishLocal(it, transfer.file.uri) }
        handler.removeCallbacks(transfer.timeout)
        context.mainExecutor.execute { DownloadHelper.showSaved(context, transfer.fileName) }
    }

    /** Gives up on a download; [id] is its token, or its transfer id once [begin] succeeded. */
    @JavascriptInterface
    @Synchronized
    fun fail(id: String?) {
        if (id == null) return
        recordFailed(id)
        val transfer = transfers.remove(id)
        if (transfer != null) {
            handler.removeCallbacks(transfer.timeout)
            transfer.file.discard()
            notifyFailed()
        } else if (tokens.discard(id)) {
            notifyFailed()
        }
    }

    private fun recordFailed(id: String?) {
        recordKeys.remove(id)?.let(tracker::failLocal)
    }

    private fun notifyFailed() {
        context.mainExecutor.execute { DownloadHelper.showFailed(context) }
    }

    companion object {
        const val JS_NAME = "tobiraBlobDownload"
        const val MAX_BYTES = 100L * 1024 * 1024
        private const val CHUNK_BYTES = 1024 * 1024
        private const val IDLE_TIMEOUT_MS = 30_000L

        fun isBlobUrl(url: String): Boolean = url.startsWith("blob:", ignoreCase = true)

        fun buildScript(token: String, blobUrl: String): String =
            "$SCRIPT(${JSONObject.quote(token)}, ${JSONObject.quote(blobUrl)}, $CHUNK_BYTES);"

        private val SCRIPT = """
            (async function (token, url, chunkBytes) {
              const bridge = window.$JS_NAME;
              if (!bridge) return;
              let id = token;
              try {
                const link = Array.from(document.querySelectorAll('a[download]')).find((a) => a.href === url);
                const name = link ? link.download : '';
                const blob = await (await fetch(url)).blob();
                id = bridge.begin(token, url, blob.type, name, blob.size);
                if (!id) return;
                for (let offset = 0; offset < blob.size; offset += chunkBytes) {
                  const dataUrl = await new Promise((resolve, reject) => {
                    const reader = new FileReader();
                    reader.onload = () => resolve(reader.result);
                    reader.onerror = () => reject(reader.error);
                    reader.readAsDataURL(blob.slice(offset, offset + chunkBytes));
                  });
                  if (!bridge.append(id, dataUrl.slice(dataUrl.indexOf(',') + 1))) return;
                }
                bridge.finish(id);
              } catch (e) {
                bridge.fail(id);
              }
            })
        """.trimIndent()
    }
}
