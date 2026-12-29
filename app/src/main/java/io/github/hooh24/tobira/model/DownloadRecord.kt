package io.github.hooh24.tobira.model

enum class DownloadState(val id: String) {
    WAITING("waiting"),
    RUNNING("running"),
    DONE("done"),
    FAILED("failed"),

    /** Nothing is left on the device: deleted elsewhere, or canceled from the notification. */
    MISSING("missing"),
    ;

    val isActive: Boolean get() = this == WAITING || this == RUNNING

    companion object {
        fun fromId(id: String): DownloadState? = entries.firstOrNull { it.id == id }
    }
}

/** One line of the download list (#96). */
data class DownloadRecord(
    val key: String,
    /** The system DownloadManager's id, or null for a file tobira writes itself (blob:, data:). */
    val managerId: Long?,
    /** MediaStore URI of a finished file that tobira wrote itself. */
    val uri: String?,
    val fileName: String,
    val mimeType: String,
    val createdAt: Long,
    /** -1 while unknown. */
    val totalBytes: Long,
    val receivedBytes: Long,
    val state: DownloadState,
) {
    /** 0–100, or null when the size is unknown. */
    val percent: Int?
        get() = if (totalBytes > 0) (receivedBytes * 100 / totalBytes).toInt().coerceIn(0, 100) else null

    companion object {
        fun managerKey(id: Long): String = "manager:$id"
    }
}
