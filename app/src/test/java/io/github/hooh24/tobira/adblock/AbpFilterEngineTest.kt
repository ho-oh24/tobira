package io.github.hooh24.tobira.adblock

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AbpFilterEngineTest {

    private val page = "https://news.example.jp/article/1"
    private val S = ResourceType.SCRIPT
    private val I = ResourceType.IMAGE

    private fun engine(vararg rules: String) = AbpFilterEngine.parse(rules.joinToString("\n"))

    @Test
    fun hostAnchor() {
        val e = engine("||ads.example.com^")
        assertTrue(e.shouldBlock("https://ads.example.com/x.js", page, S))
        assertTrue(e.shouldBlock("http://cdn.ads.example.com:8080/x", page, S))
        assertTrue(e.shouldBlock("https://ads.example.com", page, S))
        assertFalse(e.shouldBlock("https://badads.example.com/x.js", page, S))
        assertFalse(e.shouldBlock("https://ads.example.com.evil.net/x.js", page, S))
        assertFalse(e.shouldBlock("https://example.com/?u=ads.example.com", page, S))
    }

    @Test
    fun partialHostAnchor() {
        val e = engine("||adserver.")
        assertTrue(e.shouldBlock("https://adserver.foo.net/a", page, S))
        assertTrue(e.shouldBlock("https://x.adserver.foo.net/a", page, S))
        assertFalse(e.shouldBlock("https://myadserver.foo.net/a", page, S))
    }

    @Test
    fun hostAnchorWithPathAndWildcard() {
        val e = engine("||example.org/ads/*.gif", "||track*.example.net^")
        assertTrue(e.shouldBlock("https://www.example.org/ads/banner/1.gif", page, I))
        assertFalse(e.shouldBlock("https://www.example.org/content/1.gif", page, I))
        assertTrue(e.shouldBlock("https://track42.example.net/p", page, I))
    }

    @Test
    fun startAndEndAnchors() {
        val e = engine("|https://bad.", "swf|")
        assertTrue(e.shouldBlock("https://bad.example/x", page, I))
        assertFalse(e.shouldBlock("https://x.com/?r=https://bad.example", page, I))
        assertTrue(e.shouldBlock("https://x.com/movie.swf", page, ResourceType.OBJECT))
        assertFalse(e.shouldBlock("https://x.com/movie.swf?x=1", page, ResourceType.OBJECT))
    }

    @Test
    fun separatorAndPlainSubstring() {
        val e = engine("/banner/*/img^", "-ad-300x250.")
        assertTrue(e.shouldBlock("https://a.com/banner/foo/img?x", page, I))
        assertTrue(e.shouldBlock("https://a.com/banner/foo/img", page, I))
        assertFalse(e.shouldBlock("https://a.com/banner/foo/imgs", page, I))
        assertTrue(e.shouldBlock("https://a.com/x-ad-300x250.png", page, I))
    }

    @Test
    fun caseInsensitiveUnlessMatchCase() {
        val e = engine("/AdBanner/*", "/TrackMe.js\$match-case")
        assertTrue(e.shouldBlock("https://a.com/adbanner/1", page, I))
        assertTrue(e.shouldBlock("https://a.com/TrackMe.js", page, S))
        assertFalse(e.shouldBlock("https://a.com/trackme.js", page, S))
    }

    @Test
    fun exceptions() {
        val e = engine("||ads.example.com^", "@@||ads.example.com/allowed/")
        assertTrue(e.shouldBlock("https://ads.example.com/blocked/x", page, S))
        assertFalse(e.shouldBlock("https://ads.example.com/allowed/x", page, S))
    }

    @Test
    fun documentException() {
        val e = engine("||ads.example.com^", "@@||trusted.jp^\$document")
        assertFalse(e.shouldBlock("https://ads.example.com/x", "https://www.trusted.jp/", S))
        assertTrue(e.shouldBlock("https://ads.example.com/x", page, S))
    }

    @Test
    fun thirdPartyOption() {
        val e = engine("||cdn.tracker.com^\$third-party", "/firstonly.\$~third-party")
        assertTrue(e.shouldBlock("https://cdn.tracker.com/t.js", "https://site.jp/", S))
        assertFalse(e.shouldBlock("https://cdn.tracker.com/t.js", "https://www.tracker.com/", S))
        assertTrue(e.shouldBlock("https://www.site.co.jp/firstonly.js", "https://site.co.jp/", S))
        assertFalse(e.shouldBlock("https://other.co.jp/firstonly.js", "https://site.co.jp/", S))
    }

    @Test
    fun domainOption() {
        val e = engine("/promo.\$domain=a.com|~sub.a.com", "/widget.\$domain=~b.com")
        assertTrue(e.shouldBlock("https://x.net/promo.js", "https://www.a.com/", S))
        assertFalse(e.shouldBlock("https://x.net/promo.js", "https://sub.a.com/", S))
        assertFalse(e.shouldBlock("https://x.net/promo.js", "https://c.com/", S))
        assertTrue(e.shouldBlock("https://x.net/widget.js", "https://c.com/", S))
        assertFalse(e.shouldBlock("https://x.net/widget.js", "https://m.b.com/", S))
    }

    @Test
    fun typeOptions() {
        val e = engine("/adimg/*\$image", "/nojs/*\$~script", "||t.com^\$xmlhttprequest,subdocument")
        assertTrue(e.shouldBlock("https://a.com/adimg/1", page, I))
        assertFalse(e.shouldBlock("https://a.com/adimg/1", page, S))
        assertTrue(e.shouldBlock("https://a.com/nojs/1", page, I))
        assertFalse(e.shouldBlock("https://a.com/nojs/1", page, S))
        assertTrue(e.shouldBlock("https://t.com/x", page, ResourceType.XMLHTTPREQUEST))
        assertTrue(e.shouldBlock("https://t.com/x", page, ResourceType.SUBDOCUMENT))
        assertFalse(e.shouldBlock("https://t.com/x", page, I))
    }

    @Test
    fun mainFrameOnlyWithDocumentOption() {
        val e = engine("||ads.example.com^", "||malware.test^\$document")
        assertFalse(e.shouldBlock("https://ads.example.com/", "https://ads.example.com/", ResourceType.DOCUMENT))
        assertTrue(e.shouldBlock("https://malware.test/", "https://malware.test/", ResourceType.DOCUMENT))
    }

    @Test
    fun skipsUnsupportedAndNonNetworkLines() {
        val e = engine(
            "[Adblock Plus 2.0]",
            "! comment ||comment.com^",
            "example.com##.ad",
            "##.banner",
            "example.com#@#.ad",
            "example.com##+js(nobab)",
            "||csp.com^\$csp=script-src 'none'",
            "||redir.com^\$redirect=noopjs",
            "||rm.com^\$removeparam=utm_source",
            "||pop.com^\$popup",
            "/^https?:\\/\\/regex\\.com/",
            "\$script,third-party",
            "||entity.com^\$domain=example.*",
            "@@||e.com^\$elemhide",
        )
        assertEquals(0, e.ruleCount)
        for (url in listOf("https://csp.com/", "https://redir.com/x.js", "https://rm.com/", "https://pop.com/", "https://regex.com/")) {
            assertFalse(url, e.shouldBlock(url, page, S))
        }
    }

    /** Selectors hidden on [url], read back from the generated stylesheet. */
    private fun AbpFilterEngine.hidden(url: String): Set<String> =
        cosmeticCss(url)?.toString().orEmpty().lines().filter { it.isNotEmpty() }
            .flatMap { rule ->
                assertTrue(rule, rule.endsWith("{display:none!important}"))
                rule.removeSuffix("{display:none!important}").split(',')
            }
            .toSet()

    @Test
    fun cosmeticGeneric() {
        val e = engine("##.ad-slot", "###banner", "##a[href^=\"https://ads.example/\"]")
        val expected = setOf(".ad-slot", "#banner", "a[href^=\"https://ads.example/\"]")
        assertEquals(expected, e.hidden(page))
        assertEquals(expected, e.hidden("http://other.test/"))
        assertEquals(3, e.cosmeticRuleCount)
        assertEquals(0, e.ruleCount)
    }

    @Test
    fun cosmeticOnlyOnWebPages() {
        val e = engine("##.ad")
        assertNull(e.cosmeticCss(null))
        assertNull(e.cosmeticCss("about:blank"))
        assertNull(e.cosmeticCss("data:text/html,x"))
        assertNull(e.cosmeticCss("file:///sdcard/a.html"))
        assertNull(engine("||ads.example.com^").cosmeticCss(page))
        assertNull(engine("a.com##.ad").cosmeticCss("https://b.com/"))
    }

    @Test
    fun cosmeticDomains() {
        val e = engine("Example.com,other.net,~sub.example.com##.ad", "deep.sub.example.com,~x.com##.deep")
        assertEquals(setOf(".ad"), e.hidden("https://example.com/"))
        assertEquals(setOf(".ad"), e.hidden("https://www.example.com:8443/a?b#c"))
        assertEquals(setOf(".ad"), e.hidden("https://other.net/"))
        assertEquals(emptySet<String>(), e.hidden("https://sub.example.com/"))
        assertEquals(setOf(".deep"), e.hidden("https://deep.sub.example.com/"))
        assertEquals(emptySet<String>(), e.hidden("https://notexample.com/"))
        assertEquals(emptySet<String>(), e.hidden("https://example.com.evil.net/"))
    }

    @Test
    fun cosmeticGenericWithExcludedDomains() {
        val e = engine("~a.com##.x", "~a.com,~b.com##.y", "~b.com##.y", "~a.com##.z", "##.z", "~a.com##.w", "a.com##.w")
        assertEquals(setOf(".x", ".y", ".z", ".w"), e.hidden("https://c.com/"))
        assertEquals(setOf(".y", ".z", ".w"), e.hidden("https://www.a.com/"))
        assertEquals(setOf(".x", ".z", ".w"), e.hidden("https://b.com/"))
    }

    @Test
    fun cosmeticExceptions() {
        val e = engine(
            "##.ad",
            "##.banner",
            "shop.com##.promo",
            "shop.com##.side",
            "shop.com,~m.shop.com#@#.ad",
            "www.shop.com#@#.promo",
        )
        assertEquals(setOf(".ad", ".banner"), e.hidden(page))
        assertEquals(setOf(".banner", ".promo", ".side"), e.hidden("https://shop.com/"))
        assertEquals(setOf(".banner", ".side"), e.hidden("https://www.shop.com/"))
        assertEquals(setOf(".ad", ".banner", ".promo", ".side"), e.hidden("https://m.shop.com/"))
    }

    @Test
    fun cosmeticExceptionsWithoutIncludedDomains() {
        val e = engine("#@#.ad", "##.ad", "a.com##.ad", "##.b", "~a.com#@#.b", "##.c")
        assertEquals(setOf(".b", ".c"), e.hidden("https://a.com/"))
        assertEquals(setOf(".c"), e.hidden("https://b.com/"))
    }

    /** Exceptions rewrite only their own part of the prebuilt stylesheet; the rest must survive. */
    @Test
    fun cosmeticExceptionsAcrossChunks() {
        val size = CosmeticIndex.CHUNK_SIZE
        val all = (0 until size * 3 + 10).map { if (it % 5 == 0) "div[id=\"x$it\"]" else ".ad$it" }
        val gone = listOf(0, size - 1, size * 3 + 9).map { all[it] }
        val e = engine(*(all.map { "##$it" } + gone.map { "a.com#@#$it" }).toTypedArray())
        assertEquals(all.toSet(), e.hidden(page))
        assertEquals(all.toSet() - gone.toSet(), e.hidden("https://a.com/"))
    }

    @Test
    fun cosmeticSharesGenericPartAndKeepsLatestPage() {
        val e = engine("##.ad", "##.banner", "a.com##.only-a", "b.com#@#.ad")
        val a = e.cosmeticCss("https://a.com/")!!
        assertSame(a, e.cosmeticCss("https://a.com/other"))
        val other = e.cosmeticCss("https://c.com/")!!
        assertSame(a.generic, other.generic)
        assertNotEquals(a.key, other.key)
        assertEquals(other.key, e.cosmeticCss("https://d.com/")!!.key)

        val b = e.cosmeticCss("https://b.com/")!!
        assertEquals(".banner{display:none!important}\n", b.toString())
        assertNotEquals(b.key, other.key)
        // Going back to a page does not bring up another one's stylesheet.
        assertEquals(a.toString(), e.cosmeticCss("https://a.com/").toString())
    }

    @Test
    fun cosmeticScriptCarriesTheWholeStylesheet() {
        val css = engine("##.ad", """a.com##a[href="x\\y"]""").cosmeticCss("https://a.com/")!!
        val args = CosmeticStyle.applyScript("a.com", css).substringAfterLast("})(").removeSuffix(")")
        // The arguments are JSON strings, but for the `+` between the parts of the stylesheet.
        val values = JSONArray("[" + args.replace("\" + \"", "\", \"") + "]")
        assertEquals("a.com", values.getString(0))
        assertEquals(css.key, values.getString(1))
        assertEquals(css.toString(), values.getString(2) + values.getString(3))
    }

    @Test
    fun cosmeticPageExceptions() {
        val e = engine(
            "##.ad",
            "doc.com,hide.com,generic.com##.own",
            "@@||doc.com^\$document",
            "@@||hide.com^\$elemhide",
            "@@||generic.com^\$generichide",
            "@@||network.com^",
            "||ads.example.com^",
        )
        assertNull(e.cosmeticCss("https://www.doc.com/"))
        assertNull(e.cosmeticCss("https://hide.com/a"))
        assertEquals(setOf(".own"), e.hidden("https://generic.com/"))
        assertEquals(setOf(".ad"), e.hidden("https://network.com/"))
        // They don't let requests through.
        assertTrue(e.shouldBlock("https://ads.example.com/x.js", "https://hide.com/", S))
        assertTrue(e.shouldBlock("https://ads.example.com/x.js", "https://generic.com/", S))
        assertEquals(3, e.ruleCount)
        assertEquals(4, e.cosmeticRuleCount)
    }

    @Test
    fun cosmeticSkipsExtendedSyntax() {
        val e = engine(
            "a.com#?#.ad:-abp-has(.x)",
            "a.com#\$#abort-on-property-read x",
            "a.com#@?#.ad",
            "a.com#@\$#.ad",
            "a.com#%#window.x=1",
            "a.com##+js(nobab)",
            "a.com##^script:has-text(ads)",
            "a.com##.ad:-abp-contains(x)",
            "a.com##.ad:has-text(PR)",
            "a.com##.ad:not(:has-text(PR))",
            "a.com##:xpath(//div)",
            "a.com##.ad:upward(2)",
            "a.com##.ad:remove()",
            "a.com##.ad:style(color: red)",
            "a.com##.ad:matches-css(position: fixed)",
            "a.com##.ad:matches-css-before(content: x)",
            "a.com##.ad:min-text-length(3)",
            "example.*##.ad",
            "/regex/##.ad",
            "! ##.comment",
            "[\$path=/x]a.com##.ad",
        )
        assertEquals(0, e.cosmeticRuleCount)
        assertNull(e.cosmeticCss("https://a.com/"))
        // Native CSS pseudo-classes are kept.
        assertEquals(setOf("div:has(> .ad)"), engine("##div:has(> .ad)").hidden(page))
    }

    @Test
    fun cosmeticSkipsSelectorsThatCouldBreakTheStylesheet() {
        val e = engine(
            "##",
            "a.com##   ",
            "##.a{color:red}",
            "##.a}",
            "##.a</style><script>alert(1)</script>",
            "##.a</STYLE >",
            "##.a /* x",
            "##a[href=\"x]",
            "##a[href='x",
            "##.a:not(.b",
            "##.a([)]",
            "##.a\\",
            "##@import 'https://evil.test/x.css';",
        )
        assertEquals(0, e.cosmeticRuleCount)
        assertNull(e.cosmeticCss(page))
        for (raw in listOf("##.a\n.b", "##.a\r.b", "##.a\u000C.b")) assertNull(CosmeticRuleParser.parse(raw))
    }

    /** One invalid selector voids its whole CSS rule, so only certainly valid ones share a rule. */
    @Test
    fun cosmeticIsolatesUncertainSelectors() {
        val css = engine("##.a", "##.1bad", "###b", "##div:nonsense", "##.-ok").cosmeticCss(page)?.toString()
        assertEquals(
            ".a,#b,.-ok{display:none!important}\n" +
                ".1bad{display:none!important}\n" +
                "div:nonsense{display:none!important}\n",
            css,
        )
    }

    @Test
    fun cosmeticCanBeLeftOut() {
        val builder = AbpFilterEngine.Builder()
        val rules = sequenceOf("||t.com^", "##.tracker", "@@||a.com^\$elemhide")
        assertEquals(1, builder.addLines(rules, includeCosmetic = false))
        assertEquals(2, builder.addLines(sequenceOf("||u.com^", "##.ad")))
        val e = builder.build()
        assertEquals(setOf(".ad"), e.hidden("https://a.com/"))
        assertEquals(2, e.ruleCount)
        assertEquals(1, e.cosmeticRuleCount)
    }

    @Test
    fun cosmeticPerformanceOnLargeList() {
        val lines = ArrayList<String>(60_000)
        for (i in 0 until 30_000) lines.add("##.ad-$i")
        for (i in 0 until 30_000) lines.add("site$i.com,~m.site$i.com##.slot-$i")
        for (i in 0 until 2_000) lines.add("site$i.com#@#.ad-$i")
        val e = AbpFilterEngine.parse(lines.joinToString("\n"))
        assertEquals(62_000, e.cosmeticRuleCount)

        val urls = List(200) { "https://www.site$it.com/" }
        for (u in urls) e.cosmeticCss(u) // warm-up
        val t0 = System.nanoTime()
        for (u in urls) assertNotNull(e.cosmeticCss(u))
        val perPageMs = (System.nanoTime() - t0) / 1_000_000.0 / urls.size
        println("cosmetic=${"%.3f".format(perPageMs)}ms/page")
        assertTrue("css took ${perPageMs}ms", perPageMs < 20)
    }

    @Test
    fun nonHttpUrlsAreIgnored() {
        val e = engine("data:*")
        assertFalse(e.shouldBlock("data:image/png;base64,AAAA", page, I))
    }

    @Test
    fun reportsBlockingRule() {
        val e = engine("||ads.example.com^\$script")
        val rule = e.findBlockingRule("https://ads.example.com/a.js", page, S)
        assertNotNull(rule)
        assertEquals("||ads.example.com^", rule.toString())
        assertNull(e.findBlockingRule("https://ads.example.com/a.png", page, I))
    }

    @Test
    fun globEdgeCases() {
        assertTrue(Glob.matches("a*b^", "xxaxxb", 0, endAnchor = true, anchored = false))
        assertTrue(Glob.matches("a^", "a", 0, endAnchor = true, anchored = true))
        assertFalse(Glob.matches("a^b", "a", 0, endAnchor = false, anchored = true))
        assertTrue(Glob.matches("", "anything", 0, endAnchor = false, anchored = false))
    }

    @Test
    fun inferTypes() {
        assertEquals(ResourceType.SCRIPT, ResourceType.infer("https://a.com/x.js?v=1", "*/*", null))
        assertEquals(ResourceType.IMAGE, ResourceType.infer("https://a.com/p", "image/avif,image/webp,*/*", null))
        assertEquals(ResourceType.STYLESHEET, ResourceType.infer("https://a.com/p", "text/css,*/*;q=0.1", null))
        assertEquals(ResourceType.SUBDOCUMENT, ResourceType.infer("https://a.com/frame", "text/html,application/xhtml+xml", null))
        assertEquals(ResourceType.FONT, ResourceType.infer("https://a.com/f.woff2", "*/*", null))
        assertEquals(ResourceType.MEDIA, ResourceType.infer("https://a.com/v.mp4", "*/*", null))
        assertEquals(ResourceType.SCRIPT, ResourceType.infer("https://a.com/p", "*/*", "script"))
        assertEquals(ResourceType.UNKNOWN, ResourceType.infer("https://a.com/api/track", "*/*", null))
        assertEquals(ResourceType.WEBSOCKET, ResourceType.infer("wss://a.com/s", null, null))
    }

    @Test
    fun urlParts() {
        assertEquals("example.com", UrlParts.host("https://user:pw@Example.COM:8443/a?b#c"))
        assertNull(UrlParts.host("about:blank"))
        assertEquals("example.co.jp", UrlParts.registrableDomain("www.example.co.jp"))
        assertEquals("example.com", UrlParts.registrableDomain("a.b.example.com"))
        assertEquals("192.168.0.1", UrlParts.registrableDomain("192.168.0.1"))
    }

    /** Synthetic EasyList-sized list: parse time and per-request cost stay small. */
    @Test
    fun performanceOnLargeList() {
        val lines = ArrayList<String>(80_000)
        lines.add("[Adblock Plus 2.0]")
        for (i in 0 until 30_000) lines.add("||ad$i-server.example$i.com^")
        for (i in 0 until 15_000) lines.add("/banner$i/*")
        for (i in 0 until 10_000) lines.add("||cdn$i.net/ads/*\$script,third-party")
        for (i in 0 until 5_000) lines.add("-promo$i-\$domain=site$i.jp|~sub.site$i.jp")
        for (i in 0 until 3_000) lines.add("@@||ok$i.com/ads/\$script")
        for (i in 0 until 15_000) lines.add("example$i.com##.ad-$i")
        val text = lines.joinToString("\n")

        AbpFilterEngine.parse(text) // warm-up
        val t0 = System.nanoTime()
        val e = AbpFilterEngine.parse(text)
        val parseMs = (System.nanoTime() - t0) / 1_000_000
        assertEquals(63_000, e.ruleCount)

        val urls = List(2_000) { i ->
            when (i % 4) {
                0 -> "https://www.normal$i.com/static/js/app.$i.js?v=123456"
                1 -> "https://cdn${i % 10_000}.net/ads/x.js"
                2 -> "https://img.site.jp/banner${i % 15_000}/a.png"
                else -> "https://ad${i % 30_000}-server.example${i % 30_000}.com/p"
            }
        }
        repeat(2) { for (u in urls) e.shouldBlock(u, page, S) } // warm-up
        val t1 = System.nanoTime()
        var blocked = 0
        repeat(10) { for (u in urls) if (e.shouldBlock(u, page, S)) blocked++ }
        val perRequestUs = (System.nanoTime() - t1) / 1_000.0 / (urls.size * 10)
        println("parse=${parseMs}ms match=${"%.2f".format(perRequestUs)}us/request")
        assertEquals(10 * 1_500, blocked)
        assertTrue("parse took ${parseMs}ms", parseMs < 5_000)
        assertTrue("match took ${perRequestUs}us", perRequestUs < 200)
    }
}
