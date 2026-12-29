package io.github.hooh24.tobira.menu

/** Pure ordering rules for the ≡ menu (#6). */
object MenuOrder {
    const val COLUMNS = 4

    /**
     * Saved ids in their saved order, minus unknown ones and duplicates, followed by any [known]
     * ids the saved order lacks (in [known] order). An empty saved order yields [known].
     */
    fun merge(saved: List<String>, known: List<String>): List<String> {
        val knownSet = known.toSet()
        val result = LinkedHashSet<String>()
        saved.filterTo(result) { it in knownSet }
        result.addAll(known)
        return result.toList()
    }

    fun visible(order: List<String>, hidden: Set<String>, unhideable: Set<String>): List<String> =
        order.filter { it !in hidden || it in unhideable }
}
