package io.github.hooh24.tobira.ui

/** What a swipe on the address bar leads to (#77, #99, #119). */
internal sealed interface TabSwipeTarget {
    data class Existing(val index: Int) : TabSwipeTarget
    data object NewTab : TabSwipeTarget
    data object None : TabSwipeTarget

    companion object {
        /** The places of the tabs last looked at at [viewedAt], oldest first; if at the same time, as they are. */
        fun viewedOrder(viewedAt: List<Long>): List<Int> = viewedAt.indices.sortedBy { viewedAt[it] }

        /** As below, going through the tabs in [order], which has the places of all of them. */
        fun at(order: List<Int>, index: Int, step: Int, lastUnused: Boolean): TabSwipeTarget =
            when (val target = at(order.indexOf(index), step, order.size, lastUnused)) {
                is Existing -> Existing(order[target.index])
                else -> target
            }

        /**
         * What is [step] places after the tab at [index] out of [count]. A new tab comes after the
         * last one, unless that is an unused one itself ([lastUnused]). Otherwise wraps around.
         */
        fun at(index: Int, step: Int, count: Int, lastUnused: Boolean): TabSwipeTarget {
            if (index !in 0 until count) return None
            if (step == 0) return Existing(index)
            if (step > 0 && !lastUnused) {
                val place = (index + step) % (count + 1)
                return if (place == count) NewTab else Existing(place)
            }
            return if (count == 1) None else Existing(Math.floorMod(index + step, count))
        }
    }
}
