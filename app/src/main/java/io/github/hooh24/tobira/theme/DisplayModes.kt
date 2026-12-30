package io.github.hooh24.tobira.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import io.github.hooh24.tobira.storage.BrowserPrefs

/**
 * Puts the chosen [DisplayMode] in effect (#148). The colors are ordinary resources, the light ones in
 * values-notnight. Open screens are recreated, except those that handle uiMode changes themselves.
 */
object DisplayModes {

    /** At the start, and after every change of the setting. Main thread only. */
    fun apply(context: Context) {
        val mode = BrowserPrefs(context).displayMode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // The system remembers this one, for the starting window it shows before the app runs.
            // AppCompat is left to follow it: set to the same mode it changes the resources of the open
            // screens first, the system then puts the old ones back for a while, and what is colored
            // meanwhile, or a whole screen that was not in front, keeps the wrong colors (#171).
            context.getSystemService(UiModeManager::class.java).setApplicationNightMode(
                when (mode) {
                    DisplayMode.DARK -> UiModeManager.MODE_NIGHT_YES
                    DisplayMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    // For an app this means the system's setting.
                    DisplayMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                },
            )
            return
        }
        AppCompatDelegate.setDefaultNightMode(
            when (mode) {
                DisplayMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                DisplayMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                DisplayMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            },
        )
    }
}
