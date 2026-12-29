package io.github.hooh24.tobira.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import android.view.PixelCopy
import android.view.View
import android.view.Window
import io.github.hooh24.tobira.storage.TabStateStore
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/**
 * Pictures of the tabs' pages for the tab list (#103), kept on disk so tabs whose WebView is gone
 * still have one. Call it on the main thread only; encoding and files stay on one background thread.
 */
class TabThumbnails(
    private val window: Window,
    /** Used on the background thread only. */
    private val store: TabStateStore,
    /** The part of the window that shows nothing but the page, or null if something covers it. */
    private val pageArea: (View) -> Rect?,
) {
    /** The picture of a tab arrived or was replaced. */
    var onChanged: ((tabId: String) -> Unit)? = null

    private class Thumbnail(val url: String, val bitmap: Bitmap)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "tab-thumbnails")
    }
    private val cache = object : LruCache<String, Thumbnail>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Thumbnail): Int = value.bitmap.allocationByteCount
    }

    /** The latest capture of each tab still on its way; an entry gone means its result is unwanted. */
    private val captures = HashMap<String, Any>()
    private val loading = HashSet<String>()

    /** Tabs without a usable file, so it is not looked for on every bind. */
    private val missing = HashSet<String>()
    private var closed = false

    /**
     * Takes a picture of [webView] as it is on the screen. The copy is made from the last drawn
     * frame by the render thread, so the caller may hide or cover the page right after. Without
     * [persist] the picture stays in memory only.
     */
    fun capture(tabId: String, url: String, webView: View, persist: Boolean) {
        if (closed) return
        val area = pageArea(webView) ?: return
        val (width, height) = TabThumbnailFormat.scaledSize(area.width(), area.height())
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val token = Any()
        captures[tabId] = token
        val requested = runCatching {
            // Throws while the window has no surface.
            PixelCopy.request(window, area, bitmap, { result ->
                if (!closed && captures[tabId] === token) {
                    captures.remove(tabId)
                    if (result == PixelCopy.SUCCESS) {
                        onCaptured(tabId, url, bitmap, persist)
                    } else {
                        bitmap.recycle()
                    }
                } else {
                    bitmap.recycle()
                }
            }, mainHandler)
        }
        if (requested.isFailure) {
            captures.remove(tabId)
            bitmap.recycle()
        }
    }

    private fun onCaptured(tabId: String, url: String, bitmap: Bitmap, persist: Boolean) {
        loading.remove(tabId)
        missing.remove(tabId)
        cache.put(tabId, Thumbnail(url, bitmap))
        if (persist) {
            executor.execute {
                runCatching {
                    val out = ByteArrayOutputStream()
                    if (bitmap.compress(webpLossy(), QUALITY, out)) {
                        store.save(tabId, TabThumbnailFormat.encode(url, out.toByteArray()))
                    }
                }
            }
        }
        onChanged?.invoke(tabId)
    }

    private fun webpLossy(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION") // Lossy as well, for any quality below 100.
            Bitmap.CompressFormat.WEBP
        }

    /**
     * The picture of a tab showing [url]. Null if there is none, or it has to be read from disk
     * first; [onChanged] follows in that case.
     */
    fun get(tabId: String, url: String): Bitmap? {
        if (url.isBlank()) return null
        val cached = cache.get(tabId)
        if (cached != null) return cached.bitmap.takeIf { UrlResolver.isSamePage(cached.url, url) }
        if (!closed && tabId !in missing && loading.add(tabId)) load(tabId)
        return null
    }

    private fun load(tabId: String) {
        executor.execute {
            val thumbnail = runCatching {
                store.load(tabId)?.let { TabThumbnailFormat.decode(it) }?.let { file ->
                    BitmapFactory.decodeByteArray(file.image, 0, file.image.size)
                        ?.let {
                            // Uploads it ahead of the first frame that shows it.
                            it.prepareToDraw()
                            Thumbnail(file.url, it)
                        }
                }
            }.getOrNull()
            mainHandler.post {
                // Not wanted any more if the tab was closed or captured anew meanwhile.
                if (closed || !loading.remove(tabId)) {
                    thumbnail?.bitmap?.recycle()
                    return@post
                }
                if (thumbnail == null) {
                    missing.add(tabId)
                } else {
                    cache.put(tabId, thumbnail)
                    onChanged?.invoke(tabId)
                }
            }
        }
    }

    /** For a tab that is gone for good. */
    fun delete(tabId: String) {
        captures.remove(tabId)
        loading.remove(tabId)
        missing.remove(tabId)
        cache.remove(tabId)
        if (!closed) executor.execute { store.delete(tabId) }
    }

    /** Deletes the files of every tab not in [tabIds]. */
    fun retainOnly(tabIds: Collection<String>) {
        if (!closed) executor.execute { store.retainOnly(tabIds) }
    }

    /** Frees the memory; the pictures come back from disk. */
    fun trimMemory() = cache.evictAll()

    fun close() {
        closed = true
        mainHandler.removeCallbacksAndMessages(null)
        cache.evictAll()
        // Writes already queued still finish.
        executor.shutdown()
    }

    private companion object {
        /** About ten pictures. */
        const val CACHE_BYTES = 24 * 1024 * 1024
        const val QUALITY = 75
    }
}
