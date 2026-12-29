package io.github.hooh24.tobira.searchfilter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UblacklistRulesTest {

    private fun matcher(vararg lines: String) = UblacklistRules.Matcher(UblacklistRules.parse(lines.asSequence()))

    // --- parseLine ---------------------------------------------------------------------------

    @Test
    fun parseLine_skipsCommentsBlanksAndTitle() {
        assertNull(UblacklistRules.parseLine("# comment"))
        assertNull(UblacklistRules.parseLine("   "))
        assertNull(UblacklistRules.parseLine("title/Example Domain/"))
        assertNull(UblacklistRules.parseLine("not a rule at all"))
        assertNull(UblacklistRules.parseLine("ftp://example.com/*"))
    }

    @Test
    fun parseLine_matchPattern() {
        val rule = UblacklistRules.parseLine("*://*.example.com/*")
        assertTrue(rule is UblacklistRule.Block)
    }

    @Test
    fun parseLine_regex() {
        val rule = UblacklistRules.parseLine("/example\\.com\\/bad/")
        assertTrue(rule is UblacklistRule.Block)
    }

    @Test
    fun parseLine_exception() {
        val rule = UblacklistRules.parseLine("@*://*.example.com/allowed/*")
        assertTrue(rule is UblacklistRule.Exception)
    }

    // --- match patterns -----------------------------------------------------------------------

    @Test
    fun matchPattern_starSchemeCoversHttpAndHttps() {
        val m = matcher("*://*.example.com/*")
        assertTrue(m.isBlocked("https://example.com/"))
        assertTrue(m.isBlocked("http://example.com/page"))
        assertFalse(m.isBlocked("ftp://example.com/"))
    }

    @Test
    fun matchPattern_leadingStarDotCoversDomainAndSubdomains() {
        val m = matcher("*://*.example.com/*")
        assertTrue(m.isBlocked("https://example.com/"))
        assertTrue(m.isBlocked("https://www.example.com/a"))
        assertTrue(m.isBlocked("https://deep.sub.example.com/"))
        assertFalse(m.isBlocked("https://example.com.evil.jp/"))
        assertFalse(m.isBlocked("https://notexample.com/"))
    }

    @Test
    fun matchPattern_exactHostWithoutStarDot() {
        val m = matcher("*://example.com/*")
        assertTrue(m.isBlocked("https://example.com/"))
        assertFalse(m.isBlocked("https://www.example.com/"))
    }

    @Test
    fun matchPattern_specificScheme() {
        val m = matcher("https://example.com/*")
        assertTrue(m.isBlocked("https://example.com/"))
        assertFalse(m.isBlocked("http://example.com/"))
    }

    @Test
    fun matchPattern_pathWildcard() {
        val m = matcher("*://*.example.com/wiki/*")
        assertTrue(m.isBlocked("https://example.com/wiki/Page"))
        assertFalse(m.isBlocked("https://example.com/other"))
    }

    @Test
    fun matchPattern_hostCaseInsensitive() {
        val m = matcher("*://*.Example.COM/*")
        assertTrue(m.isBlocked("https://WWW.example.com/"))
    }

    // --- regex rules --------------------------------------------------------------------------

    @Test
    fun regexRule_matchesSubstring() {
        val m = matcher("/\\.ads\\./")
        assertTrue(m.isBlocked("https://x.ads.example/"))
        assertFalse(m.isBlocked("https://example.com/"))
    }

    @Test
    fun regexRule_invalidIsSkipped() {
        assertNull(UblacklistRules.parseLine("/(/"))
        assertNull(UblacklistRules.parseLine("@/[a/"))
    }

    @Test
    fun matchPattern_withSpecialCharactersCompiles() {
        val m = matcher("*://*.example.com/a(b[c{d+e?f|g^h$*", "https://foo*bar.com/*")
        assertTrue(m.isBlocked("https://example.com/a(b[c{d+e?f|g^h$/x"))
        assertFalse(m.isBlocked("https://example.com/a"))
        assertTrue(m.isBlocked("https://foo-bar.com/"))
    }

    // --- exceptions ---------------------------------------------------------------------------

    @Test
    fun exceptionOverridesBlock() {
        val m = matcher("*://*.example.com/*", "@*://*.example.com/allowed/*")
        assertFalse(m.isBlocked("https://example.com/allowed/1"))
        assertTrue(m.isBlocked("https://example.com/blocked"))
    }

    @Test
    fun exceptionAloneBlocksNothing() {
        val m = matcher("@*://*.example.com/*")
        assertFalse(m.isBlocked("https://example.com/"))
    }

    // --- misc ---------------------------------------------------------------------------------

    @Test
    fun unparseableLinesAreSkipped() {
        val rules = UblacklistRules.parse(sequenceOf("# c", "garbage line", "*://*.ok.com/*", ""))
        assertEquals(1, rules.size)
    }

    @Test
    fun toJsJson_marksExceptions() {
        val json = UblacklistRules.toJsJson(UblacklistRules.parse(sequenceOf("*://*.a.com/*", "@/x/")))
        assertTrue(json.contains("\"x\":false"))
        assertTrue(json.contains("\"x\":true"))
    }
}
