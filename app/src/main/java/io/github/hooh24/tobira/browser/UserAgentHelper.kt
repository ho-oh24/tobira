package io.github.hooh24.tobira.browser

object UserAgentHelper {
    private val CHROME_VERSION_REGEX = Regex("Chrome/(\\d+(?:\\.\\d+)*)")
    private const val FALLBACK_CHROME_VERSION = "136.0.0.0"

    /**
     * Builds a desktop User-Agent while preserving the system WebView's Chromium version.
     */
    fun buildDesktopUserAgent(defaultUserAgent: String): String {
        val chromeVersion = CHROME_VERSION_REGEX.find(defaultUserAgent)
            ?.groupValues
            ?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
            ?: FALLBACK_CHROME_VERSION
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Safari/537.36"
    }
}
