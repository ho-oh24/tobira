package io.github.hooh24.tobira.storage

import io.github.hooh24.tobira.model.TabState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PrivateTabsNotSavedTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun normal(id: String) = TabState(id = id, url = "https://$id.test", title = id)
    private fun private(id: String) = TabState(id = id, url = "https://$id.test", title = id, isPrivate = true)

    @Test
    fun nothingOfAPrivateTabReachesTheFile() {
        val file = File(tempFolder.root, "tabs.json")
        TabStore(file).save(listOf(normal("a"), private("secret"), normal("b")), activeIndex = 2)
        assertFalse("secret" in file.readText())
        val loaded = TabStore(file).load()
        assertEquals(listOf("a", "b"), loaded.tabs.map { it.id })
        assertEquals(1, loaded.activeIndex)
    }

    @Test
    fun activeNormalTabStaysActive() {
        val tabs = listOf(private("p"), normal("a"), private("q"), normal("b"))
        assertEquals(0, TabStore.snapshotOf(tabs, 1).activeIndex)
        assertEquals(1, TabStore.snapshotOf(tabs, 3).activeIndex)
    }

    @Test
    fun activePrivateTabGivesWayToANeighbour() {
        assertEquals(1, TabStore.snapshotOf(listOf(normal("a"), private("p"), normal("b")), 1).activeIndex)
        assertEquals(0, TabStore.snapshotOf(listOf(normal("a"), private("p")), 1).activeIndex)
    }

    @Test
    fun onlyPrivateTabsSaveAnEmptyList() {
        val file = File(tempFolder.root, "tabs.json")
        TabStore(file).save(listOf(private("p"), private("q")), activeIndex = 1)
        val loaded = TabStore(file).load()
        assertEquals(emptyList<Any>(), loaded.tabs)
        assertEquals(0, loaded.activeIndex)
    }
}
