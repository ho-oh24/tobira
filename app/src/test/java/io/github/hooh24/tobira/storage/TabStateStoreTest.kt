package io.github.hooh24.tobira.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TabStateStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var dir: File
    private lateinit var store: TabStateStore

    @Before
    fun setUp() {
        dir = File(tempFolder.root, "tab_states")
        store = TabStateStore(dir)
    }

    private fun fileNames(): Set<String> = dir.list().orEmpty().toSet()

    @Test
    fun savesAndLoadsAcrossInstances() {
        val state = ByteArray(1000) { it.toByte() }

        assertTrue(store.save("t1", state))

        assertArrayEquals(state, TabStateStore(dir).load("t1"))
        assertNull(store.load("t2"))
    }

    @Test
    fun overwritesWithoutLeavingTemporaryFiles() {
        store.save("t1", byteArrayOf(1, 2, 3))
        store.save("t1", byteArrayOf(4))

        assertArrayEquals(byteArrayOf(4), store.load("t1"))
        assertEquals(setOf("t1.state"), fileNames())
    }

    @Test
    fun unchangedStateIsNotWrittenAgain() {
        store.save("t1", byteArrayOf(1, 2, 3))
        val file = File(dir, "t1.state")
        assertTrue(file.setLastModified(1_000_000L))

        assertTrue(store.save("t1", byteArrayOf(1, 2, 3)))

        assertEquals(1_000_000L, file.lastModified())
    }

    @Test
    fun damagedFilesLoadAsNullAndCanBeReplaced() {
        store.save("t1", ByteArray(100) { 7 })
        val file = File(dir, "t1.state")
        val good = file.readBytes()
        val flipped = good.copyOf().also { it[it.lastIndex] = 0 }
        val wrongMagic = good.copyOf().also { it[0] = 0 }

        val damaged = listOf(
            ByteArray(0),
            good.copyOf(5),
            good.copyOf(good.size - 1),
            good + byteArrayOf(0),
            flipped,
            wrongMagic,
            "not a state file".toByteArray(),
        )
        for (bytes in damaged) {
            file.writeBytes(bytes)
            assertNull(store.load("t1"))
        }

        assertTrue(store.save("t1", byteArrayOf(9)))
        assertArrayEquals(byteArrayOf(9), store.load("t1"))
    }

    @Test
    fun emptyStateLoadsAsNull() {
        store.save("t1", ByteArray(0))

        assertNull(store.load("t1"))
    }

    @Test
    fun deleteRemovesOnlyThatTab() {
        store.save("t1", byteArrayOf(1))
        store.save("t2", byteArrayOf(2))

        store.delete("t1")
        store.delete("missing")

        assertEquals(setOf("t2.state"), fileNames())
    }

    @Test
    fun retainOnlyDeletesOrphansAndInterruptedWrites() {
        store.save("open", byteArrayOf(1))
        store.save("pending", byteArrayOf(2))
        store.save("orphan", byteArrayOf(3))
        File(dir, "open.state.tmp").writeBytes(byteArrayOf(4))

        store.retainOnly(listOf("open", "pending", "neverSaved"))

        assertEquals(setOf("open.state", "pending.state"), fileNames())
        assertArrayEquals(byteArrayOf(1), store.load("open"))

        store.retainOnly(emptyList())
        assertEquals(emptySet<String>(), fileNames())
    }

    @Test
    fun retainOnlyWithoutDirectoryDoesNothing() {
        store.retainOnly(listOf("t1"))

        assertFalse(dir.exists())
    }

    @Test
    fun idsThatCouldLeaveTheDirectoryAreRefused() {
        val outside = File(tempFolder.root, "tabs.state").apply { writeBytes(byteArrayOf(1)) }

        for (id in listOf("../tabs", "..\\tabs", "a/b", "", ".")) {
            assertFalse(store.save(id, byteArrayOf(2)))
            assertNull(store.load(id))
            store.delete(id)
        }

        assertArrayEquals(byteArrayOf(1), outside.readBytes())
    }

    @Test
    fun unwritableDirectoryFailsQuietly() {
        // A plain file sits where the directory should be.
        dir.writeText("x")

        assertFalse(store.save("t1", byteArrayOf(1)))
        assertNull(store.load("t1"))
        store.delete("t1")
        store.retainOnly(emptyList())
    }
}
