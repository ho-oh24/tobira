package io.github.hooh24.tobira.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlResolverTest {

    @Test
    fun blankInputReturnsNull() {
        assertNull(UrlResolver.resolveInput(""))
        assertNull(UrlResolver.resolveInput("   "))
    }

    @Test
    fun explicitSchemeIsPreserved() {
        assertEquals("https://example.com/a", UrlResolver.resolveInput("https://example.com/a"))
        assertEquals("http://example.com", UrlResolver.resolveInput("http://example.com"))
        assertEquals("about:blank", UrlResolver.resolveInput("about:blank"))
    }

    @Test
    fun domainGetsHttpsPrefix() {
        assertEquals("https://example.com", UrlResolver.resolveInput("example.com"))
        assertEquals(
            "https://sub.example.co.jp/path?x=1",
            UrlResolver.resolveInput("sub.example.co.jp/path?x=1"),
        )
        assertEquals("https://example.com:8443/app", UrlResolver.resolveInput("example.com:8443/app"))
    }

    @Test
    fun localhostAndIpGetHttpPrefix() {
        assertEquals("http://localhost", UrlResolver.resolveInput("localhost"))
        assertEquals("http://localhost:3000/test", UrlResolver.resolveInput("localhost:3000/test"))
        assertEquals("http://192.168.1.5:8080", UrlResolver.resolveInput("192.168.1.5:8080"))
        assertEquals("http://[::1]:8080/api", UrlResolver.resolveInput("[::1]:8080/api"))
    }

    @Test
    fun nonUrlTextUsesSearchTemplate() {
        val jp = UrlResolver.resolveInput("東京 天気")
        assertTrue(jp!!.startsWith("https://www.google.com/search?q="))

        val singleWord = UrlResolver.resolveInput("kotlinc")
        assertEquals("https://www.google.com/search?q=kotlinc", singleWord)

        val number = UrlResolver.resolveInput("3.14")
        assertEquals("https://www.google.com/search?q=3.14", number)
    }

    @Test
    fun sharedTextOpensTheUrlInIt() {
        val url = "https://amzn.asia/d/abc123"
        listOf(
            url,
            "商品名 テスト 100個入り $url",
            "商品名\n$url\n",
            "商品名　$url　より",
            "「商品名」（$url）",
            "See $url.",
            "(see $url).",
        ).forEach { assertEquals(it, url, UrlResolver.resolveSharedText(it)) }
        assertEquals("http://a.example/?x=1", UrlResolver.resolveSharedText("a http://a.example/?x=1 https://b.example"))
        assertEquals(
            "https://ja.wikipedia.org/wiki/扉_(曲)",
            UrlResolver.resolveSharedText("https://ja.wikipedia.org/wiki/扉_(曲)"),
        )
    }

    @Test
    fun sharedTextWithoutUrlIsSearchedAndNeverRunsOtherSchemes() {
        assertEquals("https://example.com", UrlResolver.resolveSharedText("example.com"))
        assertTrue(UrlResolver.resolveSharedText("東京 天気")!!.startsWith("https://www.google.com/search?q="))
        assertTrue(UrlResolver.resolveSharedText("javascript:alert(1)")!!.startsWith("https://www.google.com/search?q="))
        assertNull(UrlResolver.resolveSharedText(" \n"))
    }

    @Test
    fun formatForAddressBarStripsHttpsUserInfoAndTrailingSlash() {
        assertEquals("example.com", UrlResolver.formatForAddressBar("https://example.com/"))
        assertEquals("example.com/a", UrlResolver.formatForAddressBar("https://example.com/a"))
        assertEquals("http://localhost:3000", UrlResolver.formatForAddressBar("http://localhost:3000/"))
        assertEquals("evil.example/login", UrlResolver.formatForAddressBar("https://trusted.com@evil.example/login"))
        assertEquals("http://evil.example/a", UrlResolver.formatForAddressBar("http://user:pw@evil.example/a/"))
        assertEquals("", UrlResolver.formatForAddressBar(""))
    }

    @Test
    fun externalSearchInputBlocksNonWebSchemes() {
        assertEquals("https://example.com/a", UrlResolver.resolveExternalSearchInput("https://example.com/a"))
        assertEquals("https://example.com", UrlResolver.resolveExternalSearchInput("example.com"))
        assertEquals("http://localhost:8080", UrlResolver.resolveExternalSearchInput("localhost:8080"))

        for (dangerous in listOf(
            "javascript:alert(1)",
            "JAVASCRIPT:fetch('//evil')",
            "data:text/html,<script>alert(1)</script>",
            "file:///data/data/io.github.hooh24.tobira/files/history.json",
            "content://io.github.hooh24.tobira.fileprovider/opened_html/a.html",
            "about:blank",
            "view-source:https://example.com",
        )) {
            val resolved = UrlResolver.resolveExternalSearchInput(dangerous)
            assertTrue("Expected search URL for $dangerous, got $resolved", resolved!!.startsWith("https://www.google.com/search?q="))
        }
    }

    @Test
    fun samePageIgnoresFragmentAndTrailingSlash() {
        assertTrue(UrlResolver.isSamePage("https://example.com/", "https://example.com"))
        assertTrue(UrlResolver.isSamePage("https://example.com/a#top", "https://example.com/a"))
        assertFalse(UrlResolver.isSamePage("https://example.com/a", "https://example.com/b"))
        assertFalse(UrlResolver.isSamePage("https://example.com/?q=1", "https://example.com/?q=2"))
        assertFalse(UrlResolver.isSamePage("", ""))
    }
}
