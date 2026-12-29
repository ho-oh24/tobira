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
    fun formatForAddressBarStripsHttpsAndTrailingSlash() {
        assertEquals("example.com", UrlResolver.formatForAddressBar("https://example.com/"))
        assertEquals("example.com/a", UrlResolver.formatForAddressBar("https://example.com/a"))
        assertEquals("http://localhost:3000", UrlResolver.formatForAddressBar("http://localhost:3000/"))
        assertEquals("", UrlResolver.formatForAddressBar(""))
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
