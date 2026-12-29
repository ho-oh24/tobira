package io.github.hooh24.tobira.ui

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.PageOrientation
import io.github.hooh24.tobira.databinding.ItemMenuTileBinding
import io.github.hooh24.tobira.databinding.SheetMenuBinding
import io.github.hooh24.tobira.menu.ExtensionMenuItem
import io.github.hooh24.tobira.menu.MenuAction
import io.github.hooh24.tobira.menu.MenuItem
import io.github.hooh24.tobira.menu.MenuItems
import io.github.hooh24.tobira.menu.MenuOrder
import io.github.hooh24.tobira.menu.MenuToggle
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.theme.isDarkUi
import io.github.hooh24.tobira.theme.themeColor

/**
 * ≡ menu (#6): the user's items in rows of [MenuOrder.COLUMNS] tiles, in a card that floats next to the address
 * bar and is drawn out by scrolling (#173, see [FloatingMenuLayout]). A long press on a tile turns it into
 * the [MenuEditor] (#120).
 */
class BrowserMenuSheet(private val context: Context, private val prefs: BrowserPrefs) {

    data class State(
        val canGoForward: Boolean,
        val isLoading: Boolean,
        val hasUrl: Boolean,
        val isBookmarked: Boolean,
        val isQuickAccess: Boolean,
        val nightModeEnabled: Boolean,
        val desktopModeEnabled: Boolean,
        /** Ad blocking globally on (tile enabled) / on for this site (tile active). */
        val adBlockEnabled: Boolean,
        val adBlockActiveHere: Boolean,
        /** All blocking is off for now (#163). */
        val blockingPaused: Boolean,
        val orientation: PageOrientation,
    )

    /** How one action looks right now. */
    private data class Tile(
        val action: MenuItem,
        @DrawableRes val icon: Int,
        @StringRes val label: Int,
        @StringRes val contentDescription: Int,
        val enabled: Boolean,
        /** Toggle that is currently on (accent styling). */
        val active: Boolean,
    )

    private var dialog: MenuDialog? = null

    /** Opens next to [addressBar]. */
    fun show(state: State, addressBar: AddressBarLayout, onAction: (MenuItem) -> Unit) {
        open(MenuDialog(state, addressBar, onAction))
    }

    /** Only the editor, for the settings (#163); being done with it closes the menu. */
    fun showEditor() = open(MenuDialog(null, null) {})

    private fun open(menuDialog: MenuDialog) {
        dismiss()
        menuDialog.setOnDismissListener { if (dialog === menuDialog) dialog = null }
        dialog = menuDialog
        menuDialog.show()
    }

    private inner class MenuDialog(
        /** Null to have the editor alone. */
        private val state: State?,
        /** Null to be at the bottom of the screen. */
        private val addressBar: AddressBarLayout?,
        private val onAction: (MenuItem) -> Unit,
    ) : Dialog(context, R.style.ThemeOverlay_Tobira_FloatingMenu) {

        private val binding = SheetMenuBinding.inflate(LayoutInflater.from(context))
        private val editor = MenuEditor(this@BrowserMenuSheet.context, binding, prefs, onDone = ::finishEditing)

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            coverScreen()
            setContentView(binding.root)
            binding.root.placeAt(addressBar, addressBar?.position ?: AddressBarPosition.BOTTOM)
            binding.root.onClosed = ::dismiss
            binding.menuScrim.setOnClickListener { cancel() }
            binding.menuGrid.layoutManager = GridLayoutManager(context, MenuOrder.COLUMNS)
            binding.menuGrid.addItemDecoration(EndGaps((END_GAP_DP * context.resources.displayMetrics.density).toInt()))
            if (state == null) startEditing() else showTiles(state)
        }

        /** Exactly like the browser's window, so that the menu can go anywhere in it. */
        private fun coverScreen() {
            val window = window ?: return
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !context.isDarkUi
                isAppearanceLightNavigationBars = !context.isDarkUi
            }
        }

        /** "Back" and a touch outside: from the editor to the menu, and from there out of it. */
        override fun cancel() {
            if (binding.root.editing) finishEditing() else binding.root.close()
        }

        private fun showTiles(state: State) {
            binding.menuGrid.adapter = TileAdapter(
                tiles = MenuItems.visible(prefs.menuOrder, prefs.menuHidden).map { tileFor(it, state) },
                onClick = { action ->
                    dismiss()
                    onAction(action)
                },
                onLongClick = ::startEditing,
            )
        }

        private fun startEditing() {
            if (binding.root.editing) return
            editor.load()
            binding.menuGrid.isVisible = false
            binding.menuEditor.isVisible = true
            binding.root.editing = true
        }

        private fun finishEditing() {
            if (state == null) {
                binding.root.close()
                return
            }
            showTiles(state)
            binding.menuEditor.isVisible = false
            binding.menuGrid.isVisible = true
            binding.root.editing = false
        }
    }

    private fun tileFor(action: MenuItem, state: State): Tile {
        val base = Tile(action, action.icon, action.label, action.contentDescription, enabled = true, active = false)
        return when (action) {
            MenuAction.FORWARD -> base.copy(enabled = state.canGoForward)
            MenuAction.RELOAD -> if (state.isLoading) {
                base.copy(
                    icon = R.drawable.ic_close,
                    label = R.string.menu_stop,
                    contentDescription = R.string.cd_stop,
                    enabled = state.hasUrl,
                )
            } else {
                base.copy(enabled = state.hasUrl)
            }
            MenuAction.BOOKMARK -> if (state.hasUrl && state.isBookmarked) {
                base.copy(icon = R.drawable.ic_star, label = R.string.menu_bookmark_remove, active = true)
            } else {
                base.copy(enabled = state.hasUrl)
            }
            MenuAction.QUICK_ACCESS -> base.copy(
                enabled = state.hasUrl,
                active = state.hasUrl && state.isQuickAccess,
            )
            MenuAction.NIGHT_MODE -> base.copy(active = state.nightModeEnabled)
            MenuAction.DESKTOP_MODE -> base.copy(active = state.desktopModeEnabled)
            MenuAction.AD_BLOCK -> base.copy(
                enabled = state.hasUrl && state.adBlockEnabled && !state.blockingPaused,
                active = state.hasUrl && state.adBlockActiveHere,
            )
            MenuAction.BLOCK_OFF -> base.copy(active = state.blockingPaused)
            MenuAction.ORIENTATION -> base.copy(
                icon = state.orientation.icon,
                active = state.orientation != PageOrientation.AUTO,
            )
            is MenuToggle -> base.copy(active = action.setting.get(prefs))
            MenuAction.READER,
            MenuAction.FULLSCREEN,
            MenuAction.SAVE_PAGE,
            MenuAction.FIND_IN_PAGE,
            MenuAction.SHARE,
            MenuAction.OPEN_EXTERNAL,
            MenuAction.ADD_TO_HOME,
            -> base.copy(enabled = state.hasUrl)
            MenuAction.BOOKMARK_LIST,
            MenuAction.HISTORY,
            MenuAction.DOWNLOADS,
            MenuAction.TEXT_ZOOM,
            MenuAction.RECENTLY_CLOSED,
            MenuAction.PRIVATE_TAB,
            MenuAction.DISPLAY_MODE,
            MenuAction.SETTINGS,
            -> base
            is ExtensionMenuItem -> base.copy(enabled = state.hasUrl || !action.needsPage)
        }
    }

    private inner class TileAdapter(
        private val tiles: List<Tile>,
        private val onClick: (MenuItem) -> Unit,
        private val onLongClick: () -> Unit,
    ) : RecyclerView.Adapter<TileHolder>() {

        override fun getItemCount(): Int = tiles.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TileHolder {
            val holder = TileHolder(ItemMenuTileBinding.inflate(LayoutInflater.from(context), parent, false))
            holder.itemView.setOnClickListener {
                tiles.getOrNull(holder.bindingAdapterPosition)?.let { if (it.enabled) onClick(it.action) }
            }
            holder.itemView.setOnLongClickListener {
                onLongClick()
                true
            }
            return holder
        }

        override fun onBindViewHolder(holder: TileHolder, position: Int) = holder.bind(tiles[position])
    }

    private inner class TileHolder(private val binding: ItemMenuTileBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(tile: Tile) {
            binding.icMenuTile.setImageResource(tile.icon)
            binding.txtMenuTile.setText(tile.label)
            binding.root.contentDescription = context.getString(tile.contentDescription)
            binding.root.alpha = if (tile.enabled) 1f else 0.35f
            binding.root.setBackgroundResource(
                if (tile.active) R.drawable.bg_menu_tile_active else R.drawable.bg_menu_tile_flat,
            )
            val color = if (tile.active) context.themeColor(R.attr.themeAccent) else context.getColor(R.color.text_primary)
            binding.icMenuTile.imageTintList = ColorStateList.valueOf(color)
            binding.txtMenuTile.setTextColor(color)
            // Not really disabled, as that would block the long press too.
            binding.root.isClickable = tile.enabled
            binding.root.accessibilityDelegate = if (tile.enabled) null else LOOKS_DISABLED
        }
    }

    /** Above the first row and below the last. Not a padding, as the tiles fade out at the inner edge of that. */
    private class EndGaps(private val gap: Int) : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            val row = parent.getChildAdapterPosition(view) / MenuOrder.COLUMNS
            if (row == 0) outRect.top = gap
            if (row == (state.itemCount - 1) / MenuOrder.COLUMNS) outRect.bottom = gap
        }
    }

    private companion object {
        const val END_GAP_DP = 5f

        val LOOKS_DISABLED = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.isEnabled = false
            }
        }
    }

    fun isShowing(): Boolean = dialog?.isShowing == true

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }
}
