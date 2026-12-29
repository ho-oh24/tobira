package io.github.hooh24.tobira.browser

import io.github.hooh24.tobira.model.TabState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateTabSessionTest {

    private val started = mutableListOf<String>()
    private val ended = mutableListOf<String>()
    private val session = PrivateTabSession(onStart = { started += it }, onEnd = { ended += it })

    @Test
    fun tabsShareOneProfileUntilTheLastIsGone() {
        val profile = session.join("a")
        assertEquals(profile, session.join("b"))
        // Its WebView was released and created anew.
        assertEquals(profile, session.join("a"))
        assertEquals(listOf(profile), started)

        session.leave("a")
        assertEquals(emptyList<String>(), ended)
        session.leave("b")
        assertEquals(listOf(profile), ended)
    }

    @Test
    fun nextSessionGetsAnotherProfile() {
        val first = session.join("a")
        session.leave("a")
        assertNotEquals(first, session.join("b"))
    }

    @Test
    fun normalTabsLeavingChangeNothing() {
        session.leave("normal")
        session.join("a")
        session.leave("normal")
        assertEquals(emptyList<String>(), ended)
    }

    @Test
    fun endsOnceWhateverIsStillOpen() {
        val profile = session.join("a")
        session.join("b")
        session.end()
        session.leave("a")
        session.end()
        assertEquals(listOf(profile), ended)
    }

    @Test
    fun leftoversAreOnlyUnusedPrivateProfiles() {
        val old = PrivateTabSession({}, {}).join("x")
        val current = session.join("a")
        assertEquals(
            listOf(old),
            PrivateTabSession.leftovers(listOf("Default", old, current, "other"), active = setOf(current)),
        )
    }

    @Test
    fun windowIsSecretWhileAPrivateTabShows() {
        val tabs = listOf(TabState(id = "a"), TabState(id = "p", isPrivate = true))
        assertTrue(PrivateMode.isWindowSecret(tabs, shown = listOf(tabs[1]), tabListShown = false))
        assertFalse(PrivateMode.isWindowSecret(tabs, shown = listOf(tabs[0]), tabListShown = false))
        assertTrue(PrivateMode.isWindowSecret(tabs, shown = listOf(tabs[0]), tabListShown = true))
        assertTrue("beside a normal tab", PrivateMode.isWindowSecret(tabs, shown = tabs.take(2), tabListShown = false))
        assertFalse(PrivateMode.isWindowSecret(tabs.take(1), shown = listOf(tabs[0]), tabListShown = true))
    }

    @Test
    fun tabBarNamesPrivateTabsOnlyWhileTheWindowIsSecret() {
        val normal = TabState(id = "a")
        val private = TabState(id = "p", isPrivate = true)
        assertTrue(PrivateMode.hidesTitle(private, activeTab = normal))
        assertFalse(PrivateMode.hidesTitle(private, activeTab = private))
        assertFalse(PrivateMode.hidesTitle(normal, activeTab = normal))
    }
}
