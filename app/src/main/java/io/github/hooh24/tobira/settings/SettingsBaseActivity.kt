package io.github.hooh24.tobira.settings

import android.content.res.Resources
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import io.github.hooh24.tobira.databinding.ViewSettingsHeaderBinding
import io.github.hooh24.tobira.i18n.AppLanguages
import io.github.hooh24.tobira.theme.systemBarStyle

/** Shared chrome for settings screens: edge-to-edge, inset padding, header with back. */
abstract class SettingsBaseActivity : AppCompatActivity() {

    override fun getResources(): Resources = AppLanguages.localized(super.getResources())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(systemBarStyle(), systemBarStyle())
        super.onCreate(savedInstanceState)
    }

    protected fun setupScreen(
        root: View,
        header: ViewSettingsHeaderBinding,
        @StringRes title: Int,
        @DrawableRes actionIcon: Int? = null,
        @StringRes actionDescription: Int? = null,
        onAction: (() -> Unit)? = null,
    ) {
        header.txtSettingsTitle.setText(title)
        header.btnSettingsBack.setOnClickListener { finish() }
        if (actionIcon != null && onAction != null) {
            header.btnSettingsAction.setImageResource(actionIcon)
            header.btnSettingsAction.contentDescription = actionDescription?.let { getString(it) }
            header.btnSettingsAction.visibility = View.VISIBLE
            header.btnSettingsAction.setOnClickListener { onAction() }
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime(),
            )
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }
}
