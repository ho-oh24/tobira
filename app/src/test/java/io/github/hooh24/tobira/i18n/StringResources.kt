package io.github.hooh24.tobira.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Checks shared by the editions: English in values/, Japanese in values-ja/ (#90). */
object StringResources {
    private val JAPANESE = Regex("""[\p{IsHiragana}\p{IsKatakana}\p{IsHan}\u3000-\u303F\u30FB\u30FC\uFF00-\uFFEF]""")
    private val FORMAT = Regex("""%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([a-zA-Z%])""")

    /** By quantity for plurals, under "" for plain strings. */
    private fun read(file: File): Map<String, Map<String, String>> {
        val entries = children(parse(file)).map { entry ->
            entry.getAttribute("name") to when (entry.tagName) {
                "string" -> mapOf("" to entry.textContent)
                "plurals" -> children(entry).associate { it.getAttribute("quantity") to it.textContent }
                else -> error("${entry.tagName} in $file")
            }
        }
        assertEquals("$file has a name twice", entries.size, entries.toMap().size)
        return entries.toMap()
    }

    fun parse(file: File): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement

    fun children(element: Element): List<Element> =
        List(element.childNodes.length) { element.childNodes.item(it) }.filterIsInstance<Element>()

    /** Which argument is shown how; the order may differ between languages. */
    private fun arguments(text: String): List<String> {
        var next = 1
        return FORMAT.findAll(text).map { match ->
            val (index, type) = match.destructured
            if (type == "%") "%" else "${index.ifEmpty { "${next++}" }}$type"
        }.sorted().toList()
    }

    fun assertTranslated(res: File) {
        val english = read(File(res, "values/strings.xml"))
        val japanese = read(File(res, "values-ja/strings.xml"))
        assertTrue(english.isNotEmpty())
        assertEquals(english.keys, japanese.keys)
        for ((name, texts) in english) {
            val translated = japanese.getValue(name)
            val plural = "" !in texts
            assertEquals(name, if (plural) setOf("one", "other") else setOf(""), texts.keys)
            assertEquals(name, if (plural) setOf("other") else setOf(""), translated.keys)
            val all = texts.values + translated.values
            assertTrue("$name is empty", all.none { it.isBlank() })
            assertEquals("$name: formats differ", 1, all.map(::arguments).distinct().size)
        }
    }

    /** No Japanese in what every language gets; comments may have it. */
    fun assertNoJapanese(manifest: File, res: File) {
        val files = res.listFiles { dir -> dir.isDirectory && dir.name != "values-ja" }.orEmpty()
            .flatMap { it.listFiles { file -> file.extension == "xml" }.orEmpty().toList() } + manifest
        for (file in files) assertNoJapanese(file, parse(file))
    }

    private fun assertNoJapanese(file: File, node: Node) {
        val texts = List(node.attributes?.length ?: 0) { node.attributes.item(it).nodeValue } +
            listOfNotNull(node.nodeValue.takeIf { node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE })
        for (text in texts) assertTrue("$file: $text", !JAPANESE.containsMatchIn(text))
        for (i in 0 until node.childNodes.length) assertNoJapanese(file, node.childNodes.item(i))
    }
}
