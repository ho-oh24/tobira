package io.github.hooh24.tobira.i18n

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi

/**
 * The language chosen in the settings (#90).
 *
 * Android 13+ keeps and applies it itself, as the same per-app language its own settings show. For
 * older versions it is stored here, and the application and every activity pass their resources
 * through [localized]. That is on each use because the system puts its own languages back whenever
 * it rebuilds the resources: on a turn of the screen, or when the first WebView adds its assets.
 */
object AppLanguages {

    private class Resolved(val wanted: LocaleList, val shown: LocaleList)

    private val bySystem = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    // Below Android 13 only:
    @Volatile private var chosen = AppLanguage.SYSTEM
    /** Resources may differ from the system's; false leaves them alone altogether. */
    @Volatile private var active = false
    /** Resources given the wanted languages may put a later one, which they have texts for, first. */
    @Volatile private var resolved: Resolved? = null

    /** Before anything uses the application's resources. */
    fun load(context: Context) {
        if (bySystem) return
        chosen = AppLanguage.fromTag(prefs(context).getString(KEY, null))
        active = chosen != AppLanguage.SYSTEM
    }

    /** Hands a choice made before the device was updated to Android 13 to the system. */
    fun migrate(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val prefs = prefs(context)
        val stored = AppLanguage.fromTag(prefs.getString(KEY, null))
        if (stored == AppLanguage.SYSTEM) return
        val manager = localeManager(context)
        if (manager.applicationLocales.isEmpty) manager.applicationLocales = localeList(stored)
        prefs.edit().remove(KEY).apply()
    }

    fun current(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return chosen
        return AppLanguage.fromTag(localeManager(context).applicationLocales[0]?.toLanguageTag())
    }

    /** Shows [activity] in [language]; the screens below it follow when they come back. */
    fun choose(activity: Activity, language: AppLanguage) {
        if (language == current(activity)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Recreates the activity too.
            localeManager(activity).applicationLocales = localeList(language)
            return
        }
        prefs(activity).edit().putString(KEY, language.tag).apply()
        chosen = language
        active = true
        activity.recreate()
    }

    /** [resources], in the chosen language. Called very often, from any thread. */
    fun localized(resources: Resources): Resources {
        if (active) apply(resources)
        return resources
    }

    private fun apply(resources: Resources) {
        val system = Resources.getSystem().configuration.locales
        val wanted = LocaleList(*chosen.localesOver(List(system.size()) { system[it] }).toTypedArray())
        val shown = resolved?.takeIf { it.wanted == wanted }?.shown
        if (shown == null || resources.configuration.locales != shown) {
            setLocales(resources, wanted)
            resolved = Resolved(wanted, resources.configuration.locales)
        }
        // For dates and numbers.
        resolved?.shown?.let { if (LocaleList.getDefault() != it) LocaleList.setDefault(it) }
    }

    /** Gives [resources] the languages of [source], which are kept up to date. */
    fun follow(resources: Resources, source: Resources): Resources {
        val locales = source.configuration.locales
        if (resources.configuration.locales != locales) setLocales(resources, locales)
        return resources
    }

    // Contexts cannot be given another configuration later on, and recreating them loses the pages.
    @Suppress("DEPRECATION")
    private fun setLocales(resources: Resources, locales: LocaleList) {
        val configuration = Configuration(resources.configuration).apply { setLocales(locales) }
        resources.updateConfiguration(configuration, resources.displayMetrics)
    }

    private fun localeList(language: AppLanguage): LocaleList = LocaleList.forLanguageTags(language.tag.orEmpty())

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun localeManager(context: Context): LocaleManager = context.getSystemService(LocaleManager::class.java)

    /** Not among the settings that are backed up: from Android 13 on the system holds this one. */
    private fun prefs(context: Context) = context.getSharedPreferences("app_language", Context.MODE_PRIVATE)

    private const val KEY = "language"
}
