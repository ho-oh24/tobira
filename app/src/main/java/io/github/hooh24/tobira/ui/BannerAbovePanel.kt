package io.github.hooh24.tobira.ui

import android.view.View
import androidx.annotation.IdRes
import androidx.coordinatorlayout.widget.CoordinatorLayout

/** Keeps a banner right above the panel [panelId] as that slides and grows, so that it hides none of it (#155). */
class BannerAbovePanel(
    @IdRes private val panelId: Int,
    private val gap: Int,
    /** How far down its bottom may be, for while the panel is low or gone. */
    private val lowestBottom: () -> Int,
) : CoordinatorLayout.Behavior<View>() {

    override fun layoutDependsOn(parent: CoordinatorLayout, child: View, dependency: View): Boolean =
        dependency.id == panelId

    override fun onLayoutChild(parent: CoordinatorLayout, child: View, layoutDirection: Int): Boolean {
        parent.onLayoutChild(child, layoutDirection)
        place(child, parent.findViewById(panelId))
        return true
    }

    override fun onDependentViewChanged(parent: CoordinatorLayout, child: View, dependency: View): Boolean {
        place(child, dependency)
        return true
    }

    private fun place(banner: View, panel: View) {
        val top = topFor(panel.top, banner.height, gap, lowestBottom())
        banner.translationY = (top - banner.top).toFloat()
    }

    companion object {
        /** Never above the top edge: a panel that leaves too little room is overlapped a little. */
        internal fun topFor(panelTop: Int, bannerHeight: Int, gap: Int, lowestBottom: Int): Int =
            (minOf(panelTop - gap, lowestBottom) - bannerHeight).coerceAtLeast(0)
    }
}
