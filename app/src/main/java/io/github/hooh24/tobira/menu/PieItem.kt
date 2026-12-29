package io.github.hooh24.tobira.menu

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.extension.Extensions

/**
 * One pie menu item. [id] is what the saved layouts (#121) refer to, so never rename one; new items
 * get appended to existing users' layouts by [MenuOrder.merge].
 */
sealed interface PieItem {
    val id: String
    @get:DrawableRes val icon: Int
    @get:StringRes val label: Int

    /** False for items that must stay reachable. */
    val hideable: Boolean

    /** The label in the pie menu of [context], where about 5 characters fit. */
    @StringRes
    fun shortLabel(context: PieContext): Int
}

/** The browser's own pie menu items. */
enum class PieAction(
    override val id: String,
    override val icon: Int,
    override val label: Int,
    @StringRes private val shortLabel: Int,
    override val hideable: Boolean = true,
) : PieItem {
    COPY_LINK("copy_link", R.drawable.ic_copy, R.string.ctx_copy_link, R.string.pie_copy_link),
    OPEN_NEW_TAB("open_new_tab", R.drawable.ic_add, R.string.ctx_open_new_tab, R.string.pie_open_new_tab),
    OPEN_BACKGROUND(
        "open_background", R.drawable.ic_tab_background, R.string.ctx_open_background, R.string.pie_open_background,
    ),
    SAVE_IMAGE("save_image", R.drawable.ic_download, R.string.ctx_save_image, R.string.pie_save_image),
    COPY_IMAGE_URL("copy_image_url", R.drawable.ic_copy, R.string.ctx_copy_image_url, R.string.pie_copy_image_url),
    SPLIT_END("split_end", R.drawable.ic_fullscreen, R.string.split_end, R.string.pie_split_end, hideable = false),

    /** While a split is shown, this and [SPLIT_TURN] look different depending on its direction. */
    SPLIT_SWAP("split_swap", R.drawable.ic_swap_horizontal, R.string.split_swap, R.string.pie_split_swap),
    SPLIT_TURN(
        "split_turn", R.drawable.ic_split_side_by_side, R.string.split_side_by_side, R.string.pie_split_side_by_side,
    ),
    COPY_URL("copy_url", R.drawable.ic_copy, R.string.address_menu_copy, R.string.address_menu_copy),
    PASTE("paste", R.drawable.ic_paste, R.string.address_menu_paste, R.string.address_menu_paste),
    PASTE_AND_GO(
        "paste_and_go", R.drawable.ic_paste_go, R.string.address_menu_paste_and_go, R.string.pie_paste_and_go,
    ),
    ;

    override fun shortLabel(context: PieContext): Int = shortLabel
}

/** An item contributed by an extension to the pie menus of links and images. */
class ExtensionPieItem(
    override val id: String,
    override val icon: Int,
    override val label: Int,
    @StringRes private val shortLabel: Int,
    /** Where a link's items and an image's are in one pie menu, to tell them apart. */
    @StringRes private val shortLabelInImageLink: Int = shortLabel,
    /** The link or image item this one follows in the default order of every pie menu that has it. */
    val after: PieAction,
) : PieItem {
    override val hideable: Boolean get() = true

    override fun shortLabel(context: PieContext): Int =
        if (context == PieContext.IMAGE_LINK) shortLabelInImageLink else shortLabel
}

/**
 * The pie menus that can be rearranged, each on its own. A new one only needs an entry here, and to
 * read [PieItems.visible] where it opens. [id] is in the saved settings and backups: never rename it.
 */
enum class PieContext(
    val id: String,
    @StringRes val label: Int,
    /** The browser's own items, in their default order. */
    val actions: List<PieAction>,
) {
    LINK(
        "link",
        R.string.pie_context_link,
        listOf(PieAction.COPY_LINK, PieAction.OPEN_NEW_TAB, PieAction.OPEN_BACKGROUND),
    ),
    IMAGE(
        "image",
        R.string.pie_context_image,
        listOf(PieAction.SAVE_IMAGE, PieAction.COPY_IMAGE_URL),
    ),
    IMAGE_LINK("image_link", R.string.pie_context_image_link, IMAGE.actions + LINK.actions),
    SPLIT(
        "split",
        R.string.pie_context_split,
        listOf(PieAction.SPLIT_END, PieAction.SPLIT_SWAP, PieAction.SPLIT_TURN),
    ),

    /** The URL in the address bar, held (#141). */
    ADDRESS_BAR(
        "address_bar",
        R.string.pie_context_address_bar,
        listOf(PieAction.COPY_URL, PieAction.PASTE, PieAction.PASTE_AND_GO),
    ),
}

/** A pie menu's layout as it is saved; the default one is empty. */
data class SavedPieMenu(val order: List<String> = emptyList(), val hidden: Set<String> = emptySet())

/** Every pie menu item of this edition. */
object PieItems {
    private val defaultOrders: Map<PieContext, List<PieItem>> = PieContext.entries.associateWith { context ->
        withExtensions(context, Extensions.installed.flatMap { it.pieItems })
    }

    fun defaultOrder(context: PieContext): List<PieItem> = defaultOrders.getValue(context)

    /** The browser's items for [context] with each of [extra] placed after the one it names. */
    internal fun withExtensions(context: PieContext, extra: List<ExtensionPieItem>): List<PieItem> =
        context.actions.flatMap { action -> listOf(action) + extra.filter { it.after == action } }

    /** All items in the user's order (saved order merged with any new items). */
    fun ordered(context: PieContext, savedOrder: List<String>): List<PieItem> {
        val items = defaultOrder(context).associateBy { it.id }
        return MenuOrder.merge(savedOrder, items.keys.toList()).map { items.getValue(it) }
    }

    /**
     * Items shown in the pie menu, in order. Never empty: a layout from another edition may have
     * hidden everything this one has.
     */
    fun visible(context: PieContext, saved: SavedPieMenu): List<PieItem> {
        val all = ordered(context, saved.order)
        return all.filter { it.id !in saved.hidden || !it.hideable }.ifEmpty { all }
    }
}
