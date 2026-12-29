package io.github.hooh24.tobira.browser

import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Size and file contents of tab pictures (#103); no Android classes, so it can be unit tested. */
object TabThumbnailFormat {
    private const val PORTRAIT_WIDTH = 540
    private const val LANDSCAPE_WIDTH = 960

    class Decoded(val url: String, val image: ByteArray)

    /** Width and height of the picture of a page area; never larger than the area itself. */
    fun scaledSize(width: Int, height: Int): Pair<Int, Int> {
        val target = (if (width > height) LANDSCAPE_WIDTH else PORTRAIT_WIDTH).coerceAtMost(width)
        return target to (height.toFloat() * target / width).roundToInt().coerceAtLeast(1)
    }

    /** The page's URL goes with its picture, so it is never shown for a page opened later. */
    fun encode(url: String, image: ByteArray): ByteArray {
        val urlBytes = url.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(Int.SIZE_BYTES + urlBytes.size + image.size)
            .putInt(urlBytes.size)
            .put(urlBytes)
            .put(image)
            .array()
    }

    fun decode(bytes: ByteArray): Decoded? {
        if (bytes.size <= Int.SIZE_BYTES) return null
        val urlSize = ByteBuffer.wrap(bytes).getInt()
        if (urlSize < 0 || urlSize >= bytes.size - Int.SIZE_BYTES) return null
        val imageStart = Int.SIZE_BYTES + urlSize
        return Decoded(
            url = String(bytes, Int.SIZE_BYTES, urlSize, Charsets.UTF_8),
            image = bytes.copyOfRange(imageStart, bytes.size),
        )
    }
}
