package io.github.hooh24.tobira.backup

/**
 * Takes sign-in data out of URLs before they go into a settings backup (#95): `user:password@`
 * and parameters named like a key, token, password or session. The rest of the URL is kept.
 */
object UrlSecrets {
    private val USER_INFO = Regex("://[^/?#\\s]*@")
    private val PATH_SESSION = Regex(";(?:jsessionid|phpsessid|sid)=[^?#;/]*", RegexOption.IGNORE_CASE)

    private const val PREFIX = "(?:[\\w.\\[\\]%-]*(?:[._\\[-]|%5B))?"
    private const val WORDS = "token|secret|password|passwd|passphrase|pwd|pass|passcode|otp|jwt|" +
        "credentials?|signature|sig|auth|authorization|authkey|apikey|accesskey|" +
        "(?:api|access|auth|private|secret|app|license|subscription)[_-]?key|" +
        "session|sessionid|session[_-]id|sessid|phpsessid|jsessionid|sid|key"

    // A parameter that takes the search words (`%s`) is not a secret, whatever its name.
    private val PARAMETER = Regex(
        "([?&#;])(?:$PREFIX(?:$WORDS)|\\w*(?:token|secret|password|apikey))(?:\\]|%5D)?=(?![^&#]*%s)[^&#]*",
        RegexOption.IGNORE_CASE,
    )

    /** [text] is a URL, or a name that may contain one. */
    fun strip(text: String): String {
        if ("://" !in text) return text
        val withoutUser = PATH_SESSION.replace(USER_INFO.replace(text, "://"), "")
        val stripped = PARAMETER.replace(withoutUser) { it.groupValues[1] }
        if (stripped == withoutUser) return stripped
        // Separators left behind by the removed parameters.
        return stripped
            .replace(Regex("([?&#;])[&;]+"), "$1")
            .replace(Regex("[?&;]+(?=#|$)"), "")
            .removeSuffix("#")
    }
}
