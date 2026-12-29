package io.github.hooh24.tobira.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentHelperTest {

    @Test
    fun desktopUaPreservesChromiumVersionAndRemovesMobileTokens() {
        val androidUa = "Mozilla/5.0 (Linux; Android 16; SH-51F Build/S1000; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/138.0.7204.63 Mobile Safari/537.36"

        val desktopUa = UserAgentHelper.buildDesktopUserAgent(androidUa)

        assertTrue(desktopUa.contains("Chrome/138.0.7204.63"))
        assertTrue(desktopUa.contains("X11; Linux x86_64"))
        assertFalse(desktopUa.contains("Android"))
        assertFalse(desktopUa.contains("Mobile"))
        assertFalse(desktopUa.contains("; wv"))
    }

    @Test
    fun desktopUaFallsBackWhenChromeTokenMissing() {
        val desktopUa = UserAgentHelper.buildDesktopUserAgent("CustomUA/1.0")
        assertTrue(desktopUa.contains("Chrome/"))
        assertTrue(desktopUa.contains("X11; Linux x86_64"))
    }
}
