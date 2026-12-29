package io.github.hooh24.tobira.ui

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.isVisible

/**
 * Puts the tab bar at its [TabBarPosition] (#107) and the address bar at its [AddressBarPosition]
 * (#138). Only the bars themselves move to another parent; the pages stay in theirs, so they just
 * get another size.
 */
class BarPlacement(
    private val tabBar: TabBarRow,
    private val addressBar: AddressBarLayout,
    /** Where a tab bar below the page has nothing else to set it off from what is above it. */
    private val line: View,
    private val browser: BrowserLayout,
    private val top: LinearLayout,
    private val bottom: LinearLayout,
    private val side: LinearLayout,
) {
    fun apply(tabs: TabBarPosition, address: AddressBarPosition) {
        // Also cancels a drag going on in the bars.
        for (view in listOf(tabBar, line, addressBar)) (view.parent as ViewGroup).removeView(view)
        tabBar.position = tabs
        addressBar.position = address
        browser.progressOnTop = address == AddressBarPosition.TOP

        // The outer one at the top; it has its own line below it.
        if (tabs == TabBarPosition.TOP) top.addView(tabBar)
        if (address == AddressBarPosition.TOP) top.addView(addressBar)
        if (tabs.isSide) side.addView(tabBar)
        // The line is between the two, or between a tab bar on its own and the page.
        if (address == AddressBarPosition.TOP) bottom.addView(line)
        if (tabs == TabBarPosition.BOTTOM || tabs == TabBarPosition.HIDDEN) bottom.addView(tabBar)
        if (address == AddressBarPosition.BOTTOM) {
            bottom.addView(line)
            bottom.addView(addressBar)
        }
        tabBar.isVisible = tabs != TabBarPosition.HIDDEN
        line.isVisible = tabs == TabBarPosition.BOTTOM
    }
}
