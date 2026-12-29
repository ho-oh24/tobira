package io.github.hooh24.tobira.menu

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.extension.Extensions

/**
 * One ≡ menu item. [id] is what the saved order (#6) refers to, so never rename one; new
 * items get appended to existing users' layouts by [MenuOrder.merge].
 */
sealed interface MenuItem {
    val id: String
    @get:DrawableRes val icon: Int
    @get:StringRes val label: Int
    @get:StringRes val contentDescription: Int

    /** False for items that must stay reachable (the settings screen itself). */
    val hideable: Boolean

    /** True for items that are only in the menu once the user has added them. */
    val initiallyHidden: Boolean get() = false
}

/** The browser's own menu items, in their default order. */
enum class MenuAction(
    override val id: String,
    override val icon: Int,
    override val label: Int,
    override val contentDescription: Int = label,
    override val hideable: Boolean = true,
    override val initiallyHidden: Boolean = false,
) : MenuItem {
    FORWARD("forward", R.drawable.ic_forward, R.string.menu_forward, R.string.cd_forward),
    RELOAD("reload", R.drawable.ic_refresh, R.string.menu_reload, R.string.cd_reload, initiallyHidden = true),
    BOOKMARK("bookmark", R.drawable.ic_star_outline, R.string.menu_bookmark_add, R.string.cd_bookmark_toggle),
    QUICK_ACCESS("quick_access", R.drawable.ic_quick_access, R.string.menu_quick_access, R.string.cd_quick_access_toggle),
    FIND_IN_PAGE("find_in_page", R.drawable.ic_find_in_page, R.string.menu_find_in_page),
    READER("reader", R.drawable.ic_reader, R.string.menu_reader, initiallyHidden = true),
    SHARE("share", R.drawable.ic_share, R.string.menu_share),
    ADD_TO_HOME("add_to_home", R.drawable.ic_add_home, R.string.menu_add_to_home),
    OPEN_EXTERNAL("open_external", R.drawable.ic_open_external, R.string.menu_open_external_browser, initiallyHidden = true),
    BOOKMARK_LIST("bookmark_list", R.drawable.ic_star_list, R.string.menu_bookmark_list),
    HISTORY("history", R.drawable.ic_history, R.string.menu_history),
    DOWNLOADS("downloads", R.drawable.ic_download, R.string.menu_downloads),
    RECENTLY_CLOSED("recently_closed", R.drawable.ic_tab_restore, R.string.menu_recently_closed, R.string.cd_recently_closed),
    PRIVATE_TAB("private_tab", R.drawable.ic_private, R.string.menu_private_tab, R.string.cd_private_tab),
    NIGHT_MODE("night_mode", R.drawable.ic_night_mode, R.string.menu_night_mode),
    DISPLAY_MODE("display_mode", R.drawable.ic_night_mode, R.string.menu_display_mode, R.string.settings_display_mode, initiallyHidden = true),
    DESKTOP_MODE("desktop_mode", R.drawable.ic_desktop, R.string.menu_desktop_mode),
    TEXT_ZOOM("text_zoom", R.drawable.ic_text_size, R.string.menu_text_zoom, initiallyHidden = true),
    FULLSCREEN("fullscreen", R.drawable.ic_fullscreen, R.string.menu_fullscreen, initiallyHidden = true),
    ORIENTATION("orientation", R.drawable.ic_orientation_portrait, R.string.menu_orientation, initiallyHidden = true),
    SAVE_PAGE("save_page", R.drawable.ic_save, R.string.menu_save_page, initiallyHidden = true),
    BLOCK_OFF("block_off", R.drawable.ic_shield_off, R.string.menu_block_off, R.string.cd_block_off, initiallyHidden = true),
    AD_BLOCK("ad_block", R.drawable.ic_shield, R.string.menu_ad_block, R.string.cd_ad_block_toggle),
    SETTINGS("settings", R.drawable.ic_settings, R.string.menu_settings, hideable = false),
}

/** A menu item contributed by an extension (#82). */
class ExtensionMenuItem(
    override val id: String,
    override val icon: Int,
    override val label: Int,
    override val contentDescription: Int = label,
    /** The item this one follows in the default order. */
    val after: MenuAction,
    /** Disabled on the new tab page. */
    val needsPage: Boolean = false,
) : MenuItem {
    override val hideable: Boolean get() = true
}

/** Every menu item of this edition. */
object MenuItems {
    /** The switches come before the settings, which stay last. */
    private val defaultOrder: List<MenuItem> =
        withExtensions(Extensions.installed.flatMap { it.menuItems }).let { items ->
            val end = items.indexOf(MenuAction.SETTINGS)
            items.take(end) + MenuToggle.entries + items.drop(end)
        }

    private val byId: Map<String, MenuItem> = defaultOrder.associateBy { it.id }

    val defaultOrderIds: List<String> = defaultOrder.map { it.id }

    private val unhideableIds: Set<String> = defaultOrder.filterNot { it.hideable }.map { it.id }.toSet()

    /** The browser's items with each of [extra] placed after the one it names. */
    internal fun withExtensions(extra: List<ExtensionMenuItem>): List<MenuItem> =
        MenuAction.entries.flatMap { action -> listOf(action) + extra.filter { it.after == action } }

    private val initiallyHiddenIds: Set<String> =
        initiallyHidden(defaultOrder, Extensions.installed.flatMap { it.defaultHiddenActions }.toSet())

    /** The ones hidden by themselves, and those an extension has something in place of. */
    internal fun initiallyHidden(items: List<MenuItem>, replaced: Set<MenuAction>): Set<String> =
        items.filter { it.initiallyHidden || it in replaced }.map { it.id }.toSet()

    /** All items in the user's order (saved order merged with any new items). */
    fun ordered(savedOrder: List<String>): List<MenuItem> =
        MenuOrder.merge(savedOrder, defaultOrderIds).mapNotNull { byId[it] }

    /** Items shown in the menu, in order. */
    fun visible(savedOrder: List<String>, hiddenIds: Set<String>): List<MenuItem> =
        MenuOrder.visible(
            MenuOrder.merge(savedOrder, defaultOrderIds),
            // One in the saved order was there for the user to add or leave out.
            hiddenIds + (initiallyHiddenIds - savedOrder.toSet()),
            unhideableIds,
        ).mapNotNull { byId[it] }
}
