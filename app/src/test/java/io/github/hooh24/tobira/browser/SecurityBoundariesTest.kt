package io.github.hooh24.tobira.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityBoundariesTest {

    @Test
    fun localHtmlImporterRejectsFileSchemeAndOwnProviders() {
        val pkg = "io.github.hooh24.tobira"
        assertFalse(LocalHtmlImporter.isAllowedExternalContentUri("file", "", pkg))
        assertFalse(LocalHtmlImporter.isAllowedExternalContentUri("file", "localhost", pkg))
        assertFalse(LocalHtmlImporter.isAllowedExternalContentUri("content", "", pkg))
        assertFalse(LocalHtmlImporter.isAllowedExternalContentUri("content", null, pkg))
        assertFalse(LocalHtmlImporter.isAllowedExternalContentUri("content", pkg, pkg))
        assertFalse(LocalHtmlImporter.isAllowedExternalContentUri("content", "$pkg.fileprovider", pkg))
        assertFalse(LocalHtmlImporter.isAllowedExternalContentUri("CONTENT", "$pkg.oss.fileprovider", "$pkg.oss"))

        assertTrue(LocalHtmlImporter.isAllowedExternalContentUri("content", "com.android.externalstorage.documents", pkg))
        assertTrue(LocalHtmlImporter.isAllowedExternalContentUri("content", "com.android.providers.downloads.documents", pkg))
    }

    @Test
    fun localHtmlImporterDetectsAppPrivatePaths() {
        val dataDir = "/data/user/0/io.github.hooh24.tobira"
        assertTrue(LocalHtmlImporter.isAppPrivatePath("/data/user/0/io.github.hooh24.tobira", dataDir))
        assertTrue(LocalHtmlImporter.isAppPrivatePath("/data/user/0/io.github.hooh24.tobira/files/history.json", dataDir))
        assertTrue(LocalHtmlImporter.isAppPrivatePath("/data/user/0/io.github.hooh24.tobira/app_webview/Default/Cookies", dataDir))

        assertFalse(LocalHtmlImporter.isAppPrivatePath("/data/user/0/io.github.hooh24.tobira.other/files/a.html", dataDir))
        assertFalse(LocalHtmlImporter.isAppPrivatePath("/storage/emulated/0/Download/index.html", dataDir))
    }

    @Test
    fun downloadRefererAppliesStrictOriginWhenCrossOrigin() {
        assertEquals(
            "https://pixiv.example/artworks/123?p=1",
            DownloadHelper.sanitizeReferer(
                "https://user:secret@pixiv.example/artworks/123?p=1#top",
                "https://pixiv.example/img/123.jpg",
            ),
        )
        assertEquals(
            "https://pixiv.example/",
            DownloadHelper.sanitizeReferer(
                "https://pixiv.example/artworks/123?token=abc",
                "https://cdn.other.example/img/123.jpg",
            ),
        )
        assertEquals(
            "https://example.com:8443/",
            DownloadHelper.sanitizeReferer("https://example.com:8443/private/doc", "https://example.com/file.bin"),
        )
        assertNull(DownloadHelper.sanitizeReferer("https://secure.example/page", "http://plain.example/file.bin"))
        assertNull(DownloadHelper.sanitizeReferer("content://downloads/1", "https://example.com/file.bin"))
    }

    @Test
    fun downloadCookieDoesNotFollowCrossHostRedirect() {
        val jar = mapOf(
            "https://origin.example/dl" to "sid=origin_cookie",
            "https://cdn.other.example/file.png" to "cdn=other_cookie",
        )
        assertEquals(
            "explicit=1",
            DownloadHelper.cookieForHop(
                initialUrl = "https://origin.example/dl",
                currentUrl = "https://origin.example/dl2",
                explicitCookie = "explicit=1",
                cookieLookup = { jar[it] },
            ),
        )
        assertEquals(
            "cdn=other_cookie",
            DownloadHelper.cookieForHop(
                initialUrl = "https://origin.example/dl",
                currentUrl = "https://cdn.other.example/file.png",
                explicitCookie = "explicit=1",
                cookieLookup = { jar[it] },
            ),
        )
        assertNull(
            DownloadHelper.cookieForHop(
                initialUrl = "https://origin.example/dl",
                currentUrl = "https://attacker.example/steal.png",
                explicitCookie = "explicit=1",
                cookieLookup = { jar[it] },
            ),
        )
    }

    @Test
    fun externalNavigatorBlocksLocalAndScriptSchemes() {
        for (blocked in listOf("file", "FILE", "content", "javascript", "data", "blob", "about", "", null)) {
            assertFalse("Expected $blocked to be blocked", ExternalNavigator.isAllowedExternalScheme(blocked))
        }
        for (allowed in listOf("mailto", "tel", "myapp", "https", "http")) {
            assertTrue("Expected $allowed to be allowed", ExternalNavigator.isAllowedExternalScheme(allowed))
        }
    }
}
