package io.github.hooh24.tobira.theme

import android.app.Activity
import android.app.Application
import android.os.Bundle
import io.github.hooh24.tobira.TobiraApp
import io.github.hooh24.tobira.storage.BrowserPrefs
import java.util.WeakHashMap

/**
 * Gives every screen the chosen [ColorTheme] before it creates its views (#106). A screen that comes
 * back after the theme, or light and dark (#148), changed is recreated, unless it has called [apply] in its onResume and
 * recolored itself. Main thread only.
 */
object ColorThemes : Application.ActivityLifecycleCallbacks {

    private data class Look(val theme: ColorTheme, val dark: Boolean)

    private val applied = WeakHashMap<Activity, Look>()

    private fun chosen(activity: Activity) = Look(BrowserPrefs(activity).colorTheme, activity.isDarkUi)

    /** Switches [activity]'s theme to the chosen one; false if it already looked like that. */
    fun apply(activity: Activity): Boolean {
        val look = chosen(activity)
        if (applied.put(activity, look) == look) return false
        activity.setTheme(look.theme.style)
        // setTheme does nothing for the style already set, whose values may now be the light or dark ones.
        val fresh = activity.resources.newTheme().apply { applyStyle(look.theme.style, true) }
        activity.theme.setTo(fresh)
        return true
    }

    fun recreateIfChanged(activity: Activity) {
        val shown = applied[activity] ?: return
        if (shown != chosen(activity) && !activity.isFinishing) activity.recreate()
    }

    override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
        // Libraries' screens, such as the QR reader, have their own themes.
        if (activity.javaClass.name.startsWith(APP_PACKAGE)) apply(activity)
    }

    override fun onActivityPostResumed(activity: Activity) = recreateIfChanged(activity)

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private val APP_PACKAGE = TobiraApp::class.java.name.substringBeforeLast('.') + "."
}
