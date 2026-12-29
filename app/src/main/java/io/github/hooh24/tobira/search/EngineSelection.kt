package io.github.hooh24.tobira.search

/**
 * The engine picked by swiping the address bar's icon (#104), for the current edit only. Holds just
 * the ID, so an engine edited or deleted in the settings meanwhile cannot leave a stale one behind.
 */
class EngineSelection {
    private var pickedId: String? = null

    /** The picked engine, or null while input goes to the default one. */
    fun picked(config: SearchConfig): SearchEngine? =
        config.engines.firstOrNull { it.id == pickedId }?.takeIf { it.id != config.defaultEngine?.id }

    /** The engine a search would use now; null if there are none. */
    fun current(config: SearchConfig): SearchEngine? = picked(config) ?: config.defaultEngine

    /** The engine [step] places along the settings' order, wrapping around; null with no other engine. */
    fun neighbor(config: SearchConfig, step: Int): SearchEngine? {
        val engines = config.engines
        if (engines.size <= 1) return null
        return engines[(engines.indexOf(current(config)) + step).mod(engines.size)]
    }

    fun move(config: SearchConfig, step: Int) {
        val next = neighbor(config, step) ?: return
        // Back on the default means nothing picked, even if another engine becomes the default later.
        pickedId = next.id.takeIf { it != config.defaultEngine?.id }
    }

    fun reset() {
        pickedId = null
    }
}
