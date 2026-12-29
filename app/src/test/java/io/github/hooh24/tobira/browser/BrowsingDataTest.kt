package io.github.hooh24.tobira.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowsingDataTest {

    /** Records what was asked for; completes at once, or on [finish] for kinds in [deferred]. */
    private class FakeEraser(private val deferred: Set<BrowsingData> = emptySet()) : BrowsingDataEraser {
        val erased = mutableListOf<BrowsingData>()
        private val pending = mutableMapOf<BrowsingData, () -> Unit>()

        override fun erase(data: BrowsingData, onDone: () -> Unit) {
            erased.add(data)
            if (data in deferred) pending[data] = onDone else onDone()
        }

        fun finish(data: BrowsingData) = pending.remove(data)!!.invoke()
    }

    @Test
    fun nothingIsSelectedAtFirst() {
        val selection = BrowsingDataSelection()
        assertEquals(emptySet<BrowsingData>(), selection.selected)
        assertFalse(selection.canErase)
    }

    @Test
    fun canEraseOnlyWhileSomethingIsChecked() {
        val selection = BrowsingDataSelection()
        selection.set(BrowsingData.COOKIES, true)
        selection.set(BrowsingData.CACHE, true)
        assertEquals(setOf(BrowsingData.COOKIES, BrowsingData.CACHE), selection.selected)

        selection.set(BrowsingData.COOKIES, false)
        assertEquals(setOf(BrowsingData.CACHE), selection.selected)
        assertTrue(selection.canErase)

        selection.set(BrowsingData.CACHE, false)
        assertFalse(selection.canErase)
    }

    @Test
    fun selectedIsNotAffectedByLaterChanges() {
        val selection = BrowsingDataSelection()
        selection.set(BrowsingData.CACHE, true)
        val selected = selection.selected
        selection.set(BrowsingData.COOKIES, true)
        assertEquals(setOf(BrowsingData.CACHE), selected)
    }

    @Test
    fun erasesOnlyTheTargets() {
        for (data in BrowsingData.entries) {
            val eraser = FakeEraser()
            var done = 0
            eraseBrowsingData(setOf(data), eraser) { done++ }
            assertEquals(listOf(data), eraser.erased)
            assertEquals(1, done)
        }
    }

    @Test
    fun doneOnceWhenAllFinishAtOnce() {
        val eraser = FakeEraser()
        var done = 0
        eraseBrowsingData(BrowsingData.entries.toSet(), eraser) { done++ }
        assertEquals(BrowsingData.entries.toList(), eraser.erased)
        assertEquals(1, done)
    }

    @Test
    fun doneWaitsForTheLastTarget() {
        val eraser = FakeEraser(deferred = setOf(BrowsingData.COOKIES))
        var done = 0
        eraseBrowsingData(BrowsingData.entries.toSet(), eraser) { done++ }
        assertEquals(0, done)
        eraser.finish(BrowsingData.COOKIES)
        assertEquals(1, done)
    }

    @Test
    fun noTargetsDoNothing() {
        val eraser = FakeEraser()
        var done = 0
        eraseBrowsingData(emptySet(), eraser) { done++ }
        assertEquals(emptyList<BrowsingData>(), eraser.erased)
        assertEquals(0, done)
    }
}
