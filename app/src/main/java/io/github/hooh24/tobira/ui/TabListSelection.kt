package io.github.hooh24.tobira.ui

/** Which tab the open tab list stands at while the tabs change under it (#103). */
internal object TabListSelection {

    /**
     * The selected tab after [oldIds] became [newIds]. It stays, except that a tab brought to the
     * front from outside the list (undo of a close) takes over. If it was closed itself, its left
     * neighbour follows as for the active tab (#29) with [byPosition], or else the active tab.
     */
    fun afterChange(
        oldIds: List<String>,
        newIds: List<String>,
        selectedId: String?,
        oldActiveId: String?,
        activeId: String?,
        byPosition: Boolean,
    ): String? {
        // The active tab also changes when it is closed; then the old one is gone.
        if (activeId != oldActiveId && oldActiveId in newIds) return activeId
        if (selectedId in newIds) return selectedId
        val closedAt = oldIds.indexOf(selectedId)
        if (!byPosition || closedAt < 0 || newIds.isEmpty()) return activeId
        return newIds[(closedAt - 1).coerceIn(newIds.indices)]
    }
}
