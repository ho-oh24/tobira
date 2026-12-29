package io.github.hooh24.tobira.browser

import android.content.Context
import androidx.annotation.StringRes
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.storage.SitePermissionStore

/** Kinds of data the user can clear (#87), in the order they are listed. */
enum class BrowsingData(@StringRes val label: Int) {
    COOKIES(R.string.browsing_data_cookies),
    CACHE(R.string.browsing_data_cache),
    SITE_DATA(R.string.browsing_data_site_data),
}

/** What is checked in the clear-data dialog. */
class BrowsingDataSelection {
    private val checked = mutableSetOf<BrowsingData>()

    /** A copy, so later changes do not reach an erase already under way. */
    val selected: Set<BrowsingData> get() = checked.toSet()

    val canErase: Boolean get() = checked.isNotEmpty()

    fun set(data: BrowsingData, isChecked: Boolean) {
        if (isChecked) checked.add(data) else checked.remove(data)
    }
}

interface BrowsingDataEraser {
    /** Starts erasing [data] and calls [onDone] once, either before returning or later. */
    fun erase(data: BrowsingData, onDone: () -> Unit)
}

/** Erases exactly [targets]; [onDone] runs once after the last one, and never if there are none. */
fun eraseBrowsingData(targets: Set<BrowsingData>, eraser: BrowsingDataEraser, onDone: () -> Unit) {
    var remaining = targets.size
    for (data in targets) {
        eraser.erase(data) {
            remaining--
            if (remaining == 0) onDone()
        }
    }
}

/**
 * Erases the data of the WebView profiles in [profiles]: null for the one all normal tabs share, or
 * the name of a private one (#88). By default everything in use. Main thread only.
 */
class WebViewDataEraser(
    private val context: Context,
    private val profiles: List<String?> = listOf<String?>(null) + PrivateProfiles.active,
) : BrowsingDataEraser {

    override fun erase(data: BrowsingData, onDone: () -> Unit) {
        when (data) {
            BrowsingData.COOKIES -> {
                var remaining = profiles.size
                for (cookieManager in profiles.map(PrivateProfiles::cookieManager)) {
                    cookieManager.removeAllCookies {
                        cookieManager.flush()
                        remaining--
                        if (remaining == 0) onDone()
                    }
                }
            }
            BrowsingData.CACHE -> {
                // The cache is per profile, but only a WebView instance can clear it.
                for (profile in profiles) {
                    val webView = TobiraWebView(context, profile)
                    webView.clearCache(true)
                    webView.destroy()
                }
                onDone()
            }
            BrowsingData.SITE_DATA -> {
                for (profile in profiles) PrivateProfiles.webStorage(profile).deleteAllData()
                // Remembered for normal tabs only: ending a private session must not clear them.
                if (null in profiles) SitePermissionStore.forContext(context).clear()
                onDone()
            }
        }
    }
}
