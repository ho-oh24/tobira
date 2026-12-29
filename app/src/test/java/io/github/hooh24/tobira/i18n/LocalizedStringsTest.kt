package io.github.hooh24.tobira.i18n

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class LocalizedStringsTest {
    private val res = File("src/main/res")

    @Test
    fun japaneseMatchesEnglish() = StringResources.assertTranslated(res)

    @Test
    fun noJapaneseOutsideItsFolder() =
        StringResources.assertNoJapanese(File("src/main/AndroidManifest.xml"), res)

    @Test
    fun bothLanguagesAreOffered() {
        val locales = StringResources.children(StringResources.parse(File(res, "xml/locales_config.xml")))
        assertEquals(listOf("en", "ja"), locales.map { it.getAttribute("android:name") })
    }
}
