package io.github.hooh24.tobira.i18n

import android.view.View
import androidx.annotation.StringRes
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.ActivityMainBinding

/**
 * Sets the texts the main screen's layouts bring along again, after the language changed (#90).
 * Texts set from code are up to those who set them.
 */
fun ActivityMainBinding.refreshLabels() {
    fun describe(view: View, @StringRes text: Int) {
        view.contentDescription = view.context.getString(text)
    }

    btnRestoreClosedTab.setText(R.string.action_restore)
    describe(btnDismissClosedTab, R.string.cd_dismiss_restore)
    txtDuplicateTabMessage.setText(R.string.duplicate_tab_message)
    btnOpenDuplicateTab.setText(R.string.action_open)
    describe(btnDismissDuplicateTab, R.string.cd_dismiss_restore)
    btnOpenRedirectApp.setText(R.string.action_open_app)
    describe(btnDismissRedirect, R.string.cd_dismiss_restore)
    btnRestoreSession.setText(R.string.action_restore)
    describe(btnDismissRestore, R.string.cd_dismiss_restore)

    describe(btnNewTab, R.string.cd_new_tab)
    describe(btnSiteInfo, R.string.cd_site_info)
    describe(engineSwitcher, R.string.cd_search_engine)
    urlInput.setHint(R.string.url_hint)
    describe(btnQrScan, R.string.cd_qr_scan)
    describe(btnReload, R.string.cd_reload)
    describe(btnHome, R.string.cd_home)
    describe(btnTabCount, R.string.cd_tab_list)
    describe(btnMenu, R.string.cd_menu)

    findBar.findInput.setHint(R.string.find_in_page_hint)
    describe(findBar.btnFindPrevious, R.string.cd_find_previous)
    describe(findBar.btnFindNext, R.string.cd_find_next)
    describe(findBar.btnFindClose, R.string.cd_find_close)

    describe(tabListSheet.btnSheetMode, R.string.cd_tab_list_rows)
    describe(tabListSheet.btnSheetNewTab, R.string.cd_new_tab)
}
