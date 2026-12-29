package io.github.hooh24.tobira.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.hooh24.tobira.browser.SitePermission
import io.github.hooh24.tobira.browser.SitePermissionMemory

/** The user's answers to sites' permission requests (#86), one entry per origin and permission. */
class SitePermissionStore(private val prefs: SharedPreferences) : SitePermissionMemory {

    data class Entry(val origin: String, val permission: SitePermission, val allowed: Boolean)

    override fun isAllowed(origin: String, permission: SitePermission): Boolean? {
        val key = keyOf(origin, permission)
        return if (prefs.contains(key)) prefs.getBoolean(key, false) else null
    }

    override fun remember(origin: String, permission: SitePermission, allowed: Boolean) =
        prefs.edit { putBoolean(keyOf(origin, permission), allowed) }

    fun getAll(): List<Entry> = entriesOf(prefs.all)

    fun remove(origin: String, permission: SitePermission) = prefs.edit { remove(keyOf(origin, permission)) }

    fun clear() = prefs.edit { clear() }

    companion object {
        fun forContext(context: Context): SitePermissionStore =
            SitePermissionStore(context.getSharedPreferences("site_permissions", Context.MODE_PRIVATE))

        fun keyOf(origin: String, permission: SitePermission): String = "${permission.id} $origin"

        /** By host, then in the order of [SitePermission]; anything unreadable is left out. */
        fun entriesOf(stored: Map<String, *>): List<Entry> = stored.mapNotNull { (key, value) ->
            val id = key.substringBefore(' ')
            val permission = SitePermission.entries.find { it.id == id } ?: return@mapNotNull null
            Entry(key.substringAfter(' '), permission, value as? Boolean ?: return@mapNotNull null)
        }.sortedWith(compareBy({ it.origin.substringAfter("://") }, { it.origin }, { it.permission }))
    }
}
