package io.github.hooh24.tobira.browser

import androidx.webkit.UserAgentMetadata
import org.junit.Assert.assertEquals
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

    @Test
    fun desktopMetadataClearsMobileHintsAndPreservesBrands() {
        val brand = UserAgentMetadata.BrandVersion.Builder()
            .setBrand("Chromium")
            .setMajorVersion("138")
            .setFullVersion("138.0.7204.63")
            .build()
        val mobile = UserAgentMetadata.Builder()
            .setBrandVersionList(listOf(brand))
            .setFullVersion("138.0.7204.63")
            .setPlatform("Android")
            .setPlatformVersion("16.0.0")
            .setModel("SH-51F")
            .setArchitecture("arm")
            .setBitness(64)
            .setMobile(true)
            .build()

        val desktop = UserAgentHelper.buildDesktopUserAgentMetadata(mobile)

        assertFalse(desktop.isMobile)
        assertEquals("Linux", desktop.platform)
        assertEquals("", desktop.platformVersion)
        assertEquals("", desktop.model)
        assertEquals("x86", desktop.architecture)
        assertEquals(64, desktop.bitness)
        assertFalse(desktop.isWow64)
        assertEquals(listOf(brand), desktop.brandVersionList)
        assertEquals("138.0.7204.63", desktop.fullVersion)
    }

    @Test
    fun desktopViewportScriptSetsDesktopWidthInMainFrameOnly() {
        assertTrue(DesktopViewportScript.SOURCE.contains("window !== window.top"))
        assertTrue(DesktopViewportScript.SOURCE.contains(DesktopViewportScript.VIEWPORT_CONTENT))
        assertTrue(DesktopViewportScript.SOURCE.contains("MutationObserver"))
    }
}
