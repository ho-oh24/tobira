package io.github.hooh24.tobira.i18n

import java.util.Locale

/** What the app's own texts are shown in (#90); [tag] is stored, so it must not change. */
enum class AppLanguage(val tag: String?) {
    /** As the device is set. */
    SYSTEM(null),
    JAPANESE("ja"),
    ENGLISH("en"),
    ;

    val locale: Locale? = tag?.let { Locale.forLanguageTag(it) }

    /** In the language itself, so that it can be found whatever the app is shown in. */
    val nativeName: String? get() = locale?.let { it.getDisplayLanguage(it) }

    /** The chosen language, then the device's [system] ones, as Android 13+ does it. */
    fun localesOver(system: List<Locale>): List<Locale> =
        if (locale == null) system else listOf(locale) + (system - locale)

    companion object {
        /** From a language tag, with or without a region; [SYSTEM] if it is none of the app's. */
        fun fromTag(tag: String?): AppLanguage {
            val language = Locale.forLanguageTag(tag.orEmpty()).language
            return entries.find { it.locale?.language == language } ?: SYSTEM
        }
    }
}
