package io.github.hooh24.tobira.storage

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** At most the first [limit] bytes; InputStream.readNBytes, which needs Android 13. */
internal fun InputStream.readUpTo(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (out.size() < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (count < 0) break
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}
