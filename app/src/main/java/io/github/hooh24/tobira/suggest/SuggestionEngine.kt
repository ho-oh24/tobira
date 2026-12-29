package io.github.hooh24.tobira.suggest

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs [SuggestionIndex] building and querying on one background thread and delivers only the
 * latest query's result on the main thread. The index is confined to that thread.
 */
class SuggestionEngine(
    private val onResult: (input: String, rows: List<SuggestionRow.Page>) -> Unit,
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    // Executor-thread state.
    private var index: SuggestionIndex = SuggestionIndex(emptyList())

    // Shared generation counter so stale queued queries can abort before scanning.
    private val generation = AtomicInteger(0)
    // Main-thread state.
    private var lastInput: String? = null

    /** Replaces the candidate set and re-runs the last pending query, if any. */
    fun setCandidates(candidates: List<SuggestionCandidate>) {
        executor.execute { index = SuggestionIndex(candidates) }
        lastInput?.let { query(it) }
    }

    fun query(input: String) {
        lastInput = input
        val gen = generation.incrementAndGet()
        executor.execute {
            if (gen != generation.get()) return@execute
            val rows = runCatching { index.query(input) }.getOrElse { emptyList() }
            if (gen != generation.get()) return@execute
            mainHandler.post {
                if (gen == generation.get()) onResult(input, rows)
            }
        }
    }

    /** Drops any in-flight result. */
    fun cancel() {
        generation.incrementAndGet()
        lastInput = null
    }

    fun shutdown() {
        cancel()
        executor.shutdownNow()
    }
}
