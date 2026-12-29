package io.github.hooh24.tobira.ui

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewStructure
import android.webkit.HttpAuthHandler
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.databinding.DialogHttpAuthBinding

/**
 * Container view that provides [webDomain] to the Autofill Framework (Bitwarden etc.)
 * when showing an HTTP Basic/Digest auth dialog outside WebView.
 */
class AutofillWebDomainLinearLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    var webDomain: String? = null

    override fun onProvideAutofillStructure(structure: ViewStructure, flags: Int) {
        super.onProvideAutofillStructure(structure, flags)
        val domain = webDomain?.takeIf { it.isNotBlank() }
        if (domain != null) {
            structure.setWebDomain(domain)
        }
    }
}

object HttpAuthDialog {
    fun show(
        context: Context,
        host: String,
        realm: String?,
        handler: HttpAuthHandler,
    ) {
        val binding = DialogHttpAuthBinding.inflate(LayoutInflater.from(context))
        binding.httpAuthRoot.webDomain = host
        // Host is already in the title; show the realm only when the server sent one.
        val realmText = realm?.trim().orEmpty()
        binding.txtAuthRealm.text = realmText
        binding.txtAuthRealm.visibility = if (realmText.isEmpty() || realmText == host) View.GONE else View.VISIBLE

        var handled = false
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.http_auth_title, host))
            .setView(binding.root)
            .setPositiveButton(R.string.action_login) { _, _ ->
                handled = true
                handler.proceed(
                    binding.inputUsername.text?.toString().orEmpty(),
                    binding.inputPassword.text?.toString().orEmpty(),
                )
            }
            .setNegativeButton(R.string.action_cancel) { _, _ ->
                handled = true
                handler.cancel()
            }
            .setOnDismissListener {
                if (!handled) {
                    handler.cancel()
                }
            }
            .create()
        dialog.show()
    }
}
