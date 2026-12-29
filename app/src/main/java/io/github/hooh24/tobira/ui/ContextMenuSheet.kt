package io.github.hooh24.tobira.ui

import android.app.Activity
import io.github.hooh24.tobira.browser.HeldTouch
import io.github.hooh24.tobira.menu.ExtensionPieItem
import io.github.hooh24.tobira.menu.PieAction
import io.github.hooh24.tobira.menu.PieContext
import io.github.hooh24.tobira.menu.PieItem
import io.github.hooh24.tobira.menu.PieItems
import io.github.hooh24.tobira.model.ContextMenuPayload
import io.github.hooh24.tobira.storage.BrowserPrefs

/**
 * Long-press menu: a pie menu under the finger for images (#44) and links (#60), arranged by the
 * user (#121). The same items are in a list when no finger is down, the pie does not fit or the user
 * wants it that way (#161).
 */
class ContextMenuSheet(private val context: Activity) {

    interface Callbacks {
        fun onOpenLinkInNewTab(url: String)
        fun onOpenLinkInBackground(url: String)
        fun onCopyUrl(url: String)
        fun onSaveImage(payload: ContextMenuPayload)

        /** An item of an extension (#82) was chosen. */
        fun onExtensionItem(item: ExtensionPieItem, payload: ContextMenuPayload)
    }

    private val list = ActionListSheet(context)
    private val pieMenu = PieMenu(context)

    /** [touch] is the finger still holding an image; without it, images use the sheet too. */
    fun show(payload: ContextMenuPayload, touch: HeldTouch?, callbacks: Callbacks) {
        if (!payload.hasActionableTarget) return
        dismiss()

        val linkUrl = payload.linkUrl?.takeIf { it.isNotBlank() }
        val imageUrl = payload.imageUrl?.takeIf { it.isNotBlank() }
        val pieContext = when {
            imageUrl == null -> PieContext.LINK
            linkUrl == null -> PieContext.IMAGE
            else -> PieContext.IMAGE_LINK
        }
        val prefs = BrowserPrefs(context)
        val visible = PieItems.visible(pieContext, prefs.pieMenu(pieContext))
        // The same as copying the link; it stays if the user kept nothing else.
        val items = visible.filter { it != PieAction.COPY_IMAGE_URL || imageUrl != linkUrl }.ifEmpty { visible }

        fun perform(item: PieItem) = perform(item, payload, linkUrl.orEmpty(), imageUrl.orEmpty(), callbacks)

        val menuItems = items.map { item ->
            pieMenu.item(item.shortLabel(pieContext), item.label, item.icon) { perform(item) }
        }
        if (touch != null && prefs.pieMenuEnabled && pieMenu.show(menuItems, touch)) return
        list.show(linkUrl ?: imageUrl, menuItems)
    }

    /** The url an item needs is there: [PieContext] has only items for what was pressed. */
    private fun perform(
        item: PieItem,
        payload: ContextMenuPayload,
        linkUrl: String,
        imageUrl: String,
        callbacks: Callbacks,
    ) {
        when (item) {
            PieAction.COPY_LINK -> callbacks.onCopyUrl(linkUrl)
            PieAction.OPEN_NEW_TAB -> callbacks.onOpenLinkInNewTab(linkUrl)
            PieAction.OPEN_BACKGROUND -> callbacks.onOpenLinkInBackground(linkUrl)
            PieAction.SAVE_IMAGE -> callbacks.onSaveImage(payload)
            PieAction.COPY_IMAGE_URL -> callbacks.onCopyUrl(imageUrl)
            is ExtensionPieItem -> callbacks.onExtensionItem(item, payload)
            PieAction.SPLIT_END, PieAction.SPLIT_SWAP, PieAction.SPLIT_TURN,
            PieAction.COPY_URL, PieAction.PASTE, PieAction.PASTE_AND_GO,
            -> Unit
        }
    }

    fun isShowing(): Boolean = pieMenu.isShowing || list.isShowing

    fun dismiss() {
        pieMenu.dismiss()
        list.dismiss()
    }
}
