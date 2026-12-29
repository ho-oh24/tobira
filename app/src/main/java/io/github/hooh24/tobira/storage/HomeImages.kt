package io.github.hooh24.tobira.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.hooh24.tobira.model.BookmarkItem
import io.github.hooh24.tobira.search.SearchConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The pictures the user chose: the background of the new tab page and the icons of quick access
 * items (#98), and the logos of search engines (#152). They are kept as shrunken copies, so the originals may go away.
 *
 * Main thread only; disk work runs on its own thread, in order, and listeners follow on the main thread.
 */
class HomeImages private constructor(private val context: Context) {
    private val dir = File(context.filesDir, "home_images")
    private val iconDir = File(dir, "icons")
    private val backgroundFile = File(dir, "background.jpg")

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<() -> Unit>()
    private val icons = HashMap<String, Bitmap>()
    private var iconNames: Set<String> = emptySet()

    var background: Bitmap? = null
        private set

    init {
        executor.execute {
            val loaded = load(backgroundFile) ?: return@execute
            mainHandler.post {
                background = loaded
                notifyChanged()
            }
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Copies the picture at [uri]; [onResult] gets false if it cannot be read or saved. */
    fun setBackground(uri: Uri, onResult: (Boolean) -> Unit) {
        val metrics = context.resources.displayMetrics
        val shortSide = min(metrics.widthPixels, metrics.heightPixels)
        val longSide = max(metrics.widthPixels, metrics.heightPixels)
        executor.execute {
            val picture = decode(uri) { width, height -> coverScale(width, height, shortSide, longSide) }
                ?.takeIf { save(it, backgroundFile, Bitmap.CompressFormat.JPEG) }
            mainHandler.post {
                if (picture != null) {
                    background = picture
                    notifyChanged()
                }
                onResult(picture != null)
            }
        }
    }

    fun removeBackground() {
        executor.execute {
            backgroundFile.delete()
            // Posted, so that it also undoes a picture still being saved.
            mainHandler.post {
                background = null
                notifyChanged()
            }
        }
    }

    /** Reads the picture at [uri] as a square icon, which [addIcon] then keeps. */
    fun readIcon(uri: Uri, onResult: (Bitmap?) -> Unit) {
        executor.execute {
            val icon = decode(uri) { width, height -> coverScale(width, height, ICON_PX, ICON_PX) }?.let { picture ->
                val side = min(picture.width, picture.height)
                Bitmap.createBitmap(picture, (picture.width - side) / 2, (picture.height - side) / 2, side, side)
            }
            mainHandler.post { onResult(icon) }
        }
    }

    /** Reads the picture at [uri] whole, in whatever shape, for [addIcon]. */
    fun readLogo(uri: Uri, onResult: (Bitmap?) -> Unit) {
        executor.execute {
            val logo = decode(uri) { width, height -> min(1f, ICON_PX.toFloat() / max(width, height)) }
            // It is drawn a lot smaller.
            logo?.setHasMipMap(true)
            mainHandler.post { onResult(logo) }
        }
    }

    /** Returns the name to look the icon up by. */
    fun addIcon(icon: Bitmap): String {
        val name = "${UUID.randomUUID()}.png"
        icons[name] = icon
        iconNames = iconNames + name
        executor.execute { save(icon, File(iconDir, name), Bitmap.CompressFormat.PNG) }
        return name
    }

    /** Null while it is loading, too; the listeners follow. */
    fun icon(name: String?): Bitmap? = name?.let { icons[it] }

    /** [keepIcons] for everything that can have one. */
    fun keepIconsOf(bookmarks: List<BookmarkItem>, search: SearchConfig) {
        keepIcons((bookmarks.mapNotNull { it.icon } + search.engines.mapNotNull { it.icon }).toSet())
    }

    /** Loads the icons called [names] and deletes all others. */
    fun keepIcons(names: Set<String>) {
        if (names == iconNames && names.all { it in icons }) return
        iconNames = names
        icons.keys.retainAll(names)
        val missing = names - icons.keys
        executor.execute {
            iconDir.listFiles()?.forEach { if (it.name !in names) it.delete() }
            val loaded = missing.mapNotNull { name -> load(File(iconDir, name))?.let { name to it.apply { setHasMipMap(true) } } }
            if (loaded.isEmpty()) return@execute
            mainHandler.post {
                for ((name, icon) in loaded) if (name in iconNames) icons[name] = icon
                notifyChanged()
            }
        }
    }

    private fun notifyChanged() = listeners.toList().forEach { it() }

    private fun load(file: File): Bitmap? =
        if (file.isFile) BitmapFactory.decodeFile(file.path) else null

    private fun decode(uri: Uri, scaleFor: (Int, Int) -> Float): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            // The tab list draws the page in software.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = scaleFor(info.size.width, info.size.height)
            decoder.setTargetSize(
                (info.size.width * scale).roundToInt().coerceAtLeast(1),
                (info.size.height * scale).roundToInt().coerceAtLeast(1),
            )
        }
    } catch (e: IOException) {
        Log.w(TAG, "picture not readable", e)
        null
    } catch (e: SecurityException) {
        Log.w(TAG, "picture not readable", e)
        null
    }

    private fun save(picture: Bitmap, file: File, format: Bitmap.CompressFormat): Boolean = try {
        val bytes = ByteArrayOutputStream()
        file.parentFile?.mkdirs()
        picture.compress(format, QUALITY, bytes).also { if (it) writeAtomically(file, bytes.toByteArray()) }
    } catch (e: IOException) {
        Log.w(TAG, "picture not saved", e)
        false
    }

    companion object {
        private const val TAG = "HomeImages"
        private const val QUALITY = 90
        /** Icons are drawn at 48dp, which is 192px on the densest screens. */
        private const val ICON_PX = 192
        private const val MAX_SIDE_PX = 4096f

        @Volatile
        private var instance: HomeImages? = null

        fun get(context: Context): HomeImages =
            instance ?: synchronized(this) {
                instance ?: HomeImages(context.applicationContext).also { instance = it }
            }

        /** How far to shrink a picture that is to cover [targetWidth] x [targetHeight]; never enlarges. */
        fun coverScale(width: Int, height: Int, targetWidth: Int, targetHeight: Int): Float {
            val cover = max(targetWidth.toFloat() / width, targetHeight.toFloat() / height)
            return minOf(cover, 1f, MAX_SIDE_PX / max(width, height))
        }
    }
}
