package io.github.hooh24.tobira.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File

/** The main screen changes its language in place (#90), so no text of its layouts may be forgotten. */
class MainLabelsTest {
    private val refreshed = File("src/main/java/io/github/hooh24/tobira/i18n/MainLabels.kt").readLines()

    @Test
    fun everyLayoutTextIsRefreshed() {
        val texts = listOf("activity_main", "view_find_bar", "sheet_tab_list")
            .flatMap { textsIn(StringResources.parse(File("src/main/res/layout/$it.xml"))) }
        assertTrue(texts.isNotEmpty())
        val missing = texts.filter { (view, string) ->
            refreshed.none { Regex("""\b$view\b.*R\.string\.$string\)""").containsMatchIn(it) }
        }
        assertEquals(emptyList<Pair<String, String>>(), missing)
    }

    /** View id to string name. */
    private fun textsIn(element: Element): List<Pair<String, String>> {
        val id = element.getAttribute("android:id").substringAfter('/').ifEmpty { "(no id)" }
        val own = List(element.attributes.length) { element.attributes.item(it).nodeValue }
            .filter { it.startsWith("@string/") }
            .map { id to it.substringAfter('/') }
        return own + StringResources.children(element).flatMap(::textsIn)
    }
}
