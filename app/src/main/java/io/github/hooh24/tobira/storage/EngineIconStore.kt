package io.github.hooh24.tobira.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import io.github.hooh24.tobira.search.SearchEngine
import io.github.hooh24.tobira.search.SearchEngines
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors

/**
 * Favicons of the search engines' sites (#104), one PNG per site in [dir]. Nothing is fetched: they
 * are the icons WebView reported while the user was on the site. Icons of any other site are not
 * kept, so this never becomes a second browsing history.
 *
 * Main thread only; disk work runs on its own thread and [onChanged] follows on the main thread.
 */
class EngineIconStore(private val dir: File, private val onChanged: () -> Unit) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val icons = HashMap<String, Bitmap>()
    private var siteKeys: Set<String> = emptySet()
    @Volatile
    private var closed = false

    /** Loads the icons of [engines] and drops those of sites no engine uses any more. */
    fun setEngines(engines: List<SearchEngine>) {
        val keys = engines.mapNotNull { SearchEngines.siteKey(it.urlTemplate) }.toSet()
        if (keys == siteKeys) return
        siteKeys = keys
        icons.keys.retainAll(keys)
        val missing = keys - icons.keys
        executor.execute {
            runCatching {
                val fileNames = keys.map { fileFor(it).name }.toSet()
                dir.listFiles()?.forEach { if (it.name !in fileNames) it.delete() }
            }
            val loaded = HashMap<String, Bitmap>()
            for (key in missing) {
                val file = fileFor(key)
                if (!file.isFile) continue
                runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull()?.let { loaded[key] = it }
            }
            if (loaded.isEmpty() || closed) return@execute
            mainHandler.post {
                if (closed) return@post
                for ((key, icon) in loaded) {
                    // One received while loading is newer.
                    if (key in siteKeys && key !in icons) icons[key] = icon
                }
                onChanged()
            }
        }
    }

    fun iconFor(engine: SearchEngine): Bitmap? =
        SearchEngines.siteKey(engine.urlTemplate)?.let { icons[it] }

    /** Keeps [icon] if [pageUrl] is on a search engine's site. */
    fun onIconReceived(pageUrl: String, icon: Bitmap) {
        val key = SearchEngines.siteKey(pageUrl) ?: return
        if (key !in siteKeys || icon.isRecycled) return
        val copy = shrink(icon) ?: return
        if (icons[key]?.sameAs(copy) == true) {
            copy.recycle()
            return
        }
        icons[key] = copy
        executor.execute {
            runCatching {
                val png = ByteArrayOutputStream()
                if (copy.compress(Bitmap.CompressFormat.PNG, 100, png)) {
                    writeAtomically(fileFor(key), png.toByteArray())
                }
            }
        }
        onChanged()
    }

    /** Writes already under way still finish. */
    fun shutdown() {
        closed = true
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdown()
    }

    private fun fileFor(siteKey: String) = File(dir, "$siteKey.png")

    /** A copy of our own, as WebView may reuse its bitmap. */
    private fun shrink(icon: Bitmap): Bitmap? {
        val longest = maxOf(icon.width, icon.height)
        if (longest <= MAX_SIZE_PX) return icon.copy(Bitmap.Config.ARGB_8888, false)
        val width = (icon.width * MAX_SIZE_PX / longest).coerceAtLeast(1)
        val height = (icon.height * MAX_SIZE_PX / longest).coerceAtLeast(1)
        return Bitmap.createScaledBitmap(icon, width, height, true)
    }

    private companion object {
        /** The icon is drawn at 20dp, which is 80px on the densest screens. */
        const val MAX_SIZE_PX = 96
    }
}
