package io.github.hooh24.tobira.storage

import io.github.hooh24.tobira.model.DownloadRecord
import io.github.hooh24.tobira.model.DownloadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "downloads.json") }

    private fun managed(id: Long, state: DownloadState = DownloadState.WAITING, createdAt: Long = id) =
        DownloadRecord(
            DownloadRecord.managerKey(id), id, null, "asked$id.pdf", "application/pdf", createdAt, -1, 0, state,
        )

    private fun local(key: String, state: DownloadState, createdAt: Long = 1) =
        DownloadRecord(key, null, "content://media/$key", "$key.csv", "text/csv", createdAt, 10, 4, state)

    private fun download(id: Long, state: DownloadState, fileName: String? = "real$id.pdf") =
        ManagerDownload(id, fileName, "title$id", "application/pdf", 1000 + id, 200, 50, state)

    private fun DownloadStore.syncAll(vararg downloads: ManagerDownload) =
        sync(downloads.toList(), getAll().map { it.key }.toSet())

    private fun DownloadStore.states() = getAll().associate { it.key to it.state }

    @Test
    fun newestComesFirstAndSameKeyIsReplaced() {
        val store = DownloadStore(file)
        store.put(local("b", DownloadState.DONE, createdAt = 2))
        store.put(local("a", DownloadState.DONE, createdAt = 1))
        store.put(local("c", DownloadState.DONE, createdAt = 3))
        store.put(local("a", DownloadState.FAILED, createdAt = 4))
        assertEquals(listOf("a", "c", "b"), store.getAll().map { it.key })
    }

    @Test
    fun recordsSurviveARestart() {
        val store = DownloadStore(file)
        store.put(managed(1, DownloadState.RUNNING))
        store.put(local("done", DownloadState.DONE, createdAt = 5))
        assertEquals(store.getAll(), DownloadStore(file).getAll())
    }

    @Test
    fun localDownloadCutOffByARestartHasFailedButAManagedOneGoesOn() {
        DownloadStore(file).apply {
            put(local("cut", DownloadState.RUNNING))
            put(managed(1, DownloadState.RUNNING))
        }
        assertEquals(
            mapOf("cut" to DownloadState.FAILED, "manager:1" to DownloadState.RUNNING),
            DownloadStore(file).states(),
        )
    }

    @Test
    fun brokenFileGivesAnEmptyList() {
        file.writeText("{broken")
        assertTrue(DownloadStore(file).getAll().isEmpty())
    }

    @Test
    fun syncTakesOverNameSizeAndState() {
        val store = DownloadStore(file)
        store.put(managed(1))
        store.syncAll(download(1, DownloadState.RUNNING))
        val record = store.getAll().single()
        assertEquals("real1.pdf", record.fileName)
        assertEquals(DownloadState.RUNNING, record.state)
        assertEquals(25, record.percent)

        // No name on disk yet: the known one stays.
        store.syncAll(download(1, DownloadState.WAITING, fileName = null))
        assertEquals("real1.pdf", store.getAll().single().fileName)
    }

    @Test
    fun onlyTheFirstSyncAddsOlderDownloadsSoForgottenOnesStayForgotten() {
        val old = download(7, DownloadState.DONE, fileName = null)
        val store = DownloadStore(file)
        store.syncAll(old)
        val record = store.getAll().single()
        assertEquals("title7", record.fileName)
        assertEquals(1007, record.createdAt)

        store.remove(record.key)
        store.syncAll(old)
        assertTrue(store.getAll().isEmpty())
        DownloadStore(file).run {
            syncAll(old)
            assertTrue(getAll().isEmpty())
        }
    }

    @Test
    fun firstSyncIsRememberedEvenWithNothingToAdd() {
        DownloadStore(file).syncAll()
        val store = DownloadStore(file)
        store.syncAll(download(1, DownloadState.DONE))
        assertTrue(store.getAll().isEmpty())
    }

    @Test
    fun downloadTheSystemNoLongerKnowsIsMissingUnlessItFailed() {
        val store = DownloadStore(file)
        store.put(managed(1, DownloadState.DONE))
        store.put(managed(2, DownloadState.RUNNING))
        store.put(managed(3, DownloadState.FAILED))
        store.put(local("own", DownloadState.DONE))
        store.syncAll()
        assertEquals(
            mapOf(
                "manager:1" to DownloadState.MISSING,
                "manager:2" to DownloadState.MISSING,
                "manager:3" to DownloadState.FAILED,
                "own" to DownloadState.DONE,
            ),
            store.states(),
        )
    }

    @Test
    fun downloadStartedDuringASyncIsNotMissing() {
        val store = DownloadStore(file)
        store.put(managed(1))
        store.sync(emptyList(), knownKeys = emptySet())
        assertEquals(DownloadState.WAITING, store.getAll().single().state)
    }

    @Test
    fun syncDoesNotUndoThatTheFileWasFoundMissing() {
        val store = DownloadStore(file)
        store.put(managed(1, DownloadState.MISSING))
        store.syncAll(download(1, DownloadState.DONE))
        assertEquals(DownloadState.MISSING, store.getAll().single().state)
    }

    @Test
    fun updateOfAForgottenDownloadDoesNotBringItBack() {
        val store = DownloadStore(file)
        store.put(local("a", DownloadState.DONE))
        store.remove("a")
        store.update("a") { it.copy(state = DownloadState.MISSING) }
        assertTrue(store.getAll().isEmpty())
    }

    @Test
    fun oldestAreDroppedOverTheLimit() {
        val store = DownloadStore(file)
        store.syncAll(*Array(DownloadStore.MAX_ENTRIES + 1) { download(it.toLong(), DownloadState.DONE) })
        assertEquals(DownloadStore.MAX_ENTRIES, store.getAll().size)
        assertEquals(1L, store.getAll().last().managerId)
    }

    @Test
    fun percentIsUnknownWithoutASize() {
        assertNull(managed(1).percent)
        assertEquals(100, managed(1).copy(totalBytes = 10, receivedBytes = 12).percent)
    }
}
