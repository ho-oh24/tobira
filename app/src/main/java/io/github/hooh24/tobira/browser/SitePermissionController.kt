package io.github.hooh24.tobira.browser

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.browser.SitePermissionQueue.Answer
import io.github.hooh24.tobira.storage.SitePermissionStore

/**
 * Connects WebView's permission requests, the dialogs and Android's permissions to
 * [SitePermissionQueue] (#86). Create it before [activity] is started.
 */
class SitePermissionController(private val activity: ComponentActivity) : SitePermissionQueue.Host {

    /** Set by the owner of the WebViews. */
    var tabShown: (tabId: String) -> Boolean = { false }

    private val queue = SitePermissionQueue(SitePermissionStore.forContext(activity), this)
    private var promptDialog: AlertDialog? = null
    private var blockedDialog: AlertDialog? = null

    /** What Android was asked for, with whether it wanted an explanation at the time. */
    private var askedAndroid: Map<SitePermission, Boolean> = emptyMap()
    private var askedAndroidAt = 0L

    private val launcher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val elapsed = SystemClock.elapsedRealtime() - askedAndroidAt
        // No results means the request was interrupted, not refused.
        val blocked = if (results.isEmpty()) {
            emptySet()
        } else {
            askedAndroid.filter { (permission, rationaleBefore) ->
                !hasAndroidPermission(permission) &&
                    SitePermissionQueue.isAndroidBlocked(rationaleBefore, wantsRationale(permission), elapsed)
            }.keys
        }
        askedAndroid = emptyMap()
        queue.onAndroidPermissionResult(blocked)
    }

    /** [remember] off: the user's answers are neither used nor kept beyond the page. */
    fun onPermissionRequest(tabId: String, request: PermissionRequest, remember: Boolean) {
        val resources = request.resources
        queue.submit(
            token = request,
            tabId = tabId,
            rawOrigin = request.origin?.toString(),
            permissions = SitePermission.forWebResources(resources),
            useMemory = remember,
        ) { allowed ->
            // Throws if WebView itself has already settled the request.
            runCatching { if (allowed) request.grant(resources) else request.deny() }
        }
    }

    fun onPermissionRequestCanceled(request: PermissionRequest) = queue.cancel(request)

    fun onGeolocationRequest(
        tabId: String,
        origin: String?,
        callback: GeolocationPermissions.Callback,
        remember: Boolean,
    ) {
        queue.submit(
            token = GeolocationToken(tabId),
            tabId = tabId,
            rawOrigin = origin,
            permissions = setOf(SitePermission.LOCATION),
            useMemory = remember,
        ) { allowed ->
            // Not retained by WebView: the settings screen must be able to take it back.
            callback.invoke(origin, allowed, false)
        }
    }

    fun onGeolocationCanceled(tabId: String) = queue.cancel(GeolocationToken(tabId))

    fun onShownTabChanged() = queue.onShownTabChanged()

    fun endPage(tabId: String) = queue.endPage(tabId)

    fun close() {
        queue.close()
        blockedDialog?.dismiss()
        blockedDialog = null
    }

    override fun isTabShown(tabId: String): Boolean = tabShown(tabId)

    override fun showPrompt(prompt: SitePermissionQueue.Prompt) {
        var answer = Answer.DISMISS
        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle(activity.getString(R.string.site_permission_title, labels(prompt.permissions)))
            // In the message, which wraps: a title could cut off the end of a long host name.
            .setMessage(prompt.origin)
            .setNegativeButton(R.string.site_permission_deny) { _, _ -> answer = Answer.DENY }
            .setOnDismissListener {
                promptDialog = null
                queue.answer(prompt, answer)
            }
        if (prompt.canRemember) {
            builder.setPositiveButton(R.string.site_permission_allow) { _, _ -> answer = Answer.ALLOW }
            builder.setNeutralButton(R.string.site_permission_allow_once) { _, _ -> answer = Answer.ALLOW_ONCE }
        } else {
            builder.setPositiveButton(R.string.site_permission_allow_once) { _, _ -> answer = Answer.ALLOW_ONCE }
        }
        promptDialog = builder.show()
    }

    override fun hidePrompt() {
        val dialog = promptDialog ?: return
        promptDialog = null
        dialog.setOnDismissListener(null)
        dialog.dismiss()
    }

    override fun hasAndroidPermission(permission: SitePermission): Boolean =
        permission.androidPermissions.any {
            activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }

    override fun requestAndroidPermissions(permissions: Set<SitePermission>) {
        askedAndroid = permissions.associateWith { wantsRationale(it) }
        askedAndroidAt = SystemClock.elapsedRealtime()
        launcher.launch(permissions.flatMap { it.androidPermissions }.toTypedArray())
    }

    override fun showAndroidBlocked(permissions: Set<SitePermission>) {
        blockedDialog?.dismiss()
        blockedDialog = MaterialAlertDialogBuilder(activity)
            .setMessage(activity.getString(R.string.site_permission_android_blocked, labels(permissions)))
            .setPositiveButton(R.string.site_permission_open_settings) { _, _ ->
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.packageName, null),
                )
                runCatching { activity.startActivity(intent) }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun wantsRationale(permission: SitePermission): Boolean =
        permission.androidPermissions.any { activity.shouldShowRequestPermissionRationale(it) }

    private fun labels(permissions: Set<SitePermission>): String =
        permissions.sorted().joinToString(activity.getString(R.string.site_permission_separator)) {
            activity.getString(it.inlineLabel)
        }

    /** WebView shows one location prompt per page at a time and does not say which it takes back. */
    private data class GeolocationToken(val tabId: String)
}
