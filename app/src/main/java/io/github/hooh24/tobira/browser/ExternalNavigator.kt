package io.github.hooh24.tobira.browser

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.hooh24.tobira.MainActivity
import io.github.hooh24.tobira.R

object ExternalNavigator {

    fun openInExternalBrowser(activity: Activity, url: String) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val baseIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }

        val candidates = activity.packageManager.queryIntentActivities(
            baseIntent,
            PackageManager.MATCH_ALL,
        ).filter { it.activityInfo.packageName != activity.packageName }

        if (candidates.isEmpty()) {
            Toast.makeText(activity, R.string.toast_no_external_browser, Toast.LENGTH_SHORT).show()
            return
        }

        val chooser = Intent.createChooser(
            baseIntent,
            activity.getString(R.string.menu_open_external_browser),
        ).apply {
            putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS,
                arrayOf(ComponentName(activity, MainActivity::class.java)),
            )
        }
        runCatching { activity.startActivity(chooser) }
            .onFailure {
                Toast.makeText(activity, R.string.toast_no_external_browser, Toast.LENGTH_SHORT).show()
            }
    }

    /** Where a non-web link (custom scheme, `intent://`, `mailto:` …) should go (#18). */
    sealed interface ExternalLink {
        /** Another app can take it; ask first. [appLabel] is null when several apps can. */
        data class App(val intent: Intent, val appLabel: String?, val appIcon: Drawable?) : ExternalLink

        /** No app takes it, but the page named a web URL to load instead. */
        data class Fallback(val url: String) : ExternalLink

        /** No app takes it and there is nothing to fall back to. */
        data object Unavailable : ExternalLink

        /** Unparsable link; drop it. */
        data object Ignore : ExternalLink
    }

    private val BLOCKED_EXTERNAL_SCHEMES = setOf("file", "content", "javascript", "data", "blob", "about")
    private const val URI_GRANT_FLAGS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

    /** Whether a scheme is eligible for external app delegation from web content. */
    internal fun isAllowedExternalScheme(scheme: String?): Boolean {
        val lower = scheme?.lowercase()?.trim().orEmpty()
        return lower.isNotEmpty() && lower !in BLOCKED_EXTERNAL_SCHEMES
    }

    fun resolveExternalLink(activity: Activity, url: String): ExternalLink {
        val isIntentScheme = url.startsWith("intent:", ignoreCase = true)
        val intent = if (isIntentScheme) {
            runCatching {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                    clipData = null
                    flags = flags and URI_GRANT_FLAGS.inv()
                }
            }.getOrNull()
        } else {
            runCatching {
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                }
            }.getOrNull()
        } ?: return ExternalLink.Ignore

        if (intent.action != Intent.ACTION_VIEW) {
            return ExternalLink.Ignore
        }
        val targetScheme = intent.data?.scheme
        if (targetScheme != null && !isAllowedExternalScheme(targetScheme)) {
            return ExternalLink.Ignore
        }
        if (!isIntentScheme && !isAllowedExternalScheme(targetScheme)) {
            return ExternalLink.Ignore
        }

        val fallbackUrl = intent.getStringExtra("browser_fallback_url")
            ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }

        val pm = activity.packageManager
        val ownPackage = activity.packageName
        val candidates = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .filter { it.activityInfo.packageName != ownPackage }

        if (candidates.isEmpty()) {
            // Failing the page's own fallback, an intent:// link to a web page can still load here.
            val webData = intent.dataString
                ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            return (fallbackUrl ?: webData)?.let { ExternalLink.Fallback(it) } ?: ExternalLink.Unavailable
        }

        // The user's default for this link, or the only app that can take it; otherwise the system picks.
        val defaultPackage = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
        val target = candidates.firstOrNull { it.activityInfo.packageName == defaultPackage }
            ?: candidates.singleOrNull()
            ?: candidates.distinctBy { it.activityInfo.packageName }.singleOrNull()
        return ExternalLink.App(
            intent = intent,
            appLabel = target?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() },
            appIcon = target?.loadIcon(pm),
        )
    }

    fun launchExternalApp(activity: Activity, intent: Intent) {
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.toast_no_app_for_link, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(activity, R.string.toast_no_app_for_link, Toast.LENGTH_SHORT).show()
        } catch (_: RuntimeException) {
            Toast.makeText(activity, R.string.toast_no_app_for_link, Toast.LENGTH_SHORT).show()
        }
    }

    /** tobira takes shared text itself (#178), which is no use for what it shares. */
    fun ownShareTargets(context: Context): Array<ComponentName> =
        arrayOf(ComponentName(context, MainActivity::class.java))

    fun shareUrl(activity: Activity, url: String, title: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
            if (title.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, title)
            }
        }
        activity.startActivity(
            Intent.createChooser(shareIntent, activity.getString(R.string.menu_share))
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, ownShareTargets(activity)),
        )
    }

    fun pinShortcut(context: Context, url: String, title: String, favicon: Bitmap?) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            Toast.makeText(context, R.string.toast_shortcut_unsupported, Toast.LENGTH_SHORT).show()
            return
        }
        val label = title.ifBlank { UrlResolver.extractHost(url).ifBlank { url } }
        val launchIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage(context.packageName)
        }
        val icon = if (favicon != null && !favicon.isRecycled) {
            IconCompat.createWithBitmap(favicon)
        } else {
            IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        }
        val shortcut = ShortcutInfoCompat.Builder(
            context,
            "tobira_pin_${url.hashCode()}_${System.currentTimeMillis()}",
        )
            .setShortLabel(label.take(30))
            .setLongLabel(label.take(80))
            .setIcon(icon)
            .setIntent(launchIntent)
            .build()

        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }
}
