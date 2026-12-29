package io.github.hooh24.tobira.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.Locale

class AppLanguageTest {
    private fun locales(vararg tags: String) = tags.map { Locale.forLanguageTag(it) }

    @Test
    fun readsTagsWithAndWithoutRegion() {
        assertEquals(AppLanguage.JAPANESE, AppLanguage.fromTag("ja"))
        assertEquals(AppLanguage.JAPANESE, AppLanguage.fromTag("ja-JP"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en-GB"))
    }

    @Test
    fun anythingElseFollowsTheDevice() {
        for (tag in listOf(null, "", "fr", "not a tag")) assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(tag))
    }

    @Test
    fun namesAreInTheLanguageItself() {
        assertNull(AppLanguage.SYSTEM.nativeName)
        assertEquals("日本語", AppLanguage.JAPANESE.nativeName)
        assertEquals("English", AppLanguage.ENGLISH.nativeName)
    }

    @Test
    fun choiceComesBeforeTheDevicesLanguages() {
        val device = locales("ja-JP", "en", "fr-FR")
        assertEquals(device, AppLanguage.SYSTEM.localesOver(device))
        assertEquals(locales("en", "ja-JP", "fr-FR"), AppLanguage.ENGLISH.localesOver(device))
        assertEquals(locales("ja", "ja-JP", "en", "fr-FR"), AppLanguage.JAPANESE.localesOver(device))
    }

    /** The same languages as in Android's own per-app language setting. */
    @Test
    fun matchesTheLanguagesAndroidOffers() {
        val offered = StringResources.children(StringResources.parse(File("src/main/res/xml/locales_config.xml")))
            .map { it.getAttribute("android:name") }
        assertEquals(offered.toSet(), AppLanguage.entries.mapNotNull { it.tag }.toSet())
    }
}
