package io.github.hooh24.tobira.media

/** Which frames may report a player (#132). */
object MediaOrigin {
    /**
     * [origin] is the frame's as WebView gives it, "null" if opaque. The main frame must also be
     * that of [pageUrl]: a page being left still sends its last reports.
     */
    fun accepts(origin: String, isMainFrame: Boolean, pageUrl: String?): Boolean {
        val frame = webOrigin(origin) ?: return false
        return !isMainFrame || frame == webOrigin(pageUrl ?: return false)
    }

    /** Scheme, host and port of a web URL. */
    private fun webOrigin(url: String): String? {
        val scheme = url.substringBefore("://", "").lowercase()
        val defaultPort = when (scheme) {
            "https" -> ":443"
            "http" -> ":80"
            else -> return null
        }
        val authority = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        val host = authority.substringAfterLast('@').lowercase().removeSuffix(defaultPort)
        return if (host.isEmpty()) null else "$scheme://$host"
    }
}
