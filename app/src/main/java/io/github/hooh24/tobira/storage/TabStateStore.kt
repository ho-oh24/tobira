package io.github.hooh24.tobira.storage

import java.io.File
import java.nio.ByteBuffer
import java.util.zip.CRC32

/**
 * Back/forward history of each tab as opaque bytes, one file per tab in [dir] (#94).
 *
 * History is a convenience on top of the tab's URL, so nothing here throws: a missing, damaged or
 * unwritable file only means the tab reopens at its URL. Another instance keeps the pictures of the
 * tabs' pages the same way (#103).
 */
class TabStateStore(private val dir: File) {

    fun load(tabId: String): ByteArray? {
        val file = fileFor(tabId) ?: return null
        return runCatching { if (file.isFile) decode(file.readBytes()) else null }.getOrNull()
    }

    /** Returns whether [state] is on disk now. An unchanged state is not written again. */
    fun save(tabId: String, state: ByteArray): Boolean {
        val file = fileFor(tabId) ?: return false
        return runCatching {
            val encoded = encode(state)
            if (!file.isFile || file.length() != encoded.size.toLong() || !file.readBytes().contentEquals(encoded)) {
                writeAtomically(file, encoded)
            }
        }.isSuccess
    }

    fun delete(tabId: String) {
        val file = fileFor(tabId) ?: return
        runCatching { file.delete() }
    }

    /** Deletes the files of every tab not in [tabIds], and leftovers of interrupted writes. */
    fun retainOnly(tabIds: Collection<String>) {
        val keep = tabIds.mapNotNullTo(HashSet<String>()) { fileFor(it)?.name }
        runCatching {
            dir.listFiles()?.forEach { file ->
                if (file.name !in keep) file.delete()
            }
        }
    }

    /** Tab IDs come back from tabs.json, so one that could point outside [dir] is refused. */
    private fun fileFor(tabId: String): File? =
        if (SAFE_ID.matches(tabId)) File(dir, "$tabId.state") else null

    companion object {
        private val SAFE_ID = Regex("[A-Za-z0-9_-]+")

        /** "TBS1": bump the digit when the layout changes, so older files are ignored. */
        private const val MAGIC = 0x54425331
        private const val HEADER_SIZE = Int.SIZE_BYTES + Long.SIZE_BYTES

        /** Magic, CRC32 of the state, then the state itself. */
        internal fun encode(state: ByteArray): ByteArray =
            ByteBuffer.allocate(HEADER_SIZE + state.size)
                .putInt(MAGIC)
                .putLong(checksum(state))
                .put(state)
                .array()

        /** Null unless [bytes] are exactly what [encode] wrote; WebView must not get damaged data. */
        internal fun decode(bytes: ByteArray): ByteArray? {
            if (bytes.size <= HEADER_SIZE) return null
            val header = ByteBuffer.wrap(bytes)
            if (header.getInt() != MAGIC) return null
            val expected = header.getLong()
            val state = bytes.copyOfRange(HEADER_SIZE, bytes.size)
            return state.takeIf { checksum(it) == expected }
        }

        private fun checksum(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value
    }
}
