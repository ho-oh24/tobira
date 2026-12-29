package io.github.hooh24.tobira.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private fun matches(query: String, vararg texts: String) =
        SettingsSearch.matches(SettingsSearch.words(query), texts.toList())

    @Test
    fun blankQueryHasNoWords() {
        assertEquals(emptyList<String>(), SettingsSearch.words(""))
        assertEquals(emptyList<String>(), SettingsSearch.words(" \u3000 "))
    }

    @Test
    fun everyWordHasToBeSomewhere() {
        assertTrue(matches("幅 タブバー", "タブバー", "タブの幅"))
        assertTrue(matches("幅\u3000タブバー", "タブバー", "タブの幅"))
        assertFalse(matches("幅 アドレス", "タブバー", "タブの幅"))
    }

    @Test
    fun aWordDoesNotSpanTwoTexts() {
        assertFalse(matches("バータブ", "タブバー", "タブの幅"))
    }

    @Test
    fun writingDoesNotMatter() {
        assertTrue(matches("HOME", "Home button"))
        assertTrue(matches("ｈｏｍｅ", "Home button"))
        assertTrue(matches("たぶばー", "タブバー"))
        assertTrue(matches("ﾀﾌﾞ", "タブバー"))
        assertTrue(matches("バックグラウンド", "バックグラウンド再生"))
    }
}
