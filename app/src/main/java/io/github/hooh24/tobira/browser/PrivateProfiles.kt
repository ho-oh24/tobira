package io.github.hooh24.tobira.browser

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.ServiceWorkerClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * The WebView profiles of private tabs (#88), and the way to the cookies of a tab whichever kind it
 * is: `CookieManager.getInstance()` only knows the normal tabs' ones.
 *
 * Main thread only, except [cookieFor].
 */
object PrivateProfiles {

    /** Cookies of the profiles in use, kept because [ProfileStore] is bound to the main thread. */
    private val cookieManagers = ConcurrentHashMap<String, CookieManager>()

    /** Without this there are no private tabs; they never fall back to the normal profile. */
    val isSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    val active: Set<String> get() = cookieManagers.keys.toSet()

    /** Creates profile [name]. Its service workers get [filter] too, as no WebViewClient sees them. */
    fun start(name: String, filter: RequestFilter) {
        val profile = ProfileStore.getInstance().getOrCreateProfile(name)
        profile.serviceWorkerController.setServiceWorkerClient(FilteringServiceWorkerClient(filter))
        cookieManagers[name] = profile.cookieManager
    }

    /**
     * Empties profile [name], whose WebViews are gone. The profile itself stays until
     * [deleteLeftovers] runs in a later process.
     */
    fun end(context: Context, name: String) {
        eraseBrowsingData(BrowsingData.entries.toSet(), WebViewDataEraser(context, listOf(name))) {}
        ProfileStore.getInstance().getProfile(name)?.geolocationPermissions?.clearAll()
        cookieManagers.remove(name)
    }

    /** Deletes the profiles of earlier sessions, also those cut off by the process being killed. */
    fun deleteLeftovers() {
        if (!isSupported) return
        val store = ProfileStore.getInstance()
        for (name in PrivateTabSession.leftovers(store.allProfileNames, active)) {
            // Refused for a profile already used in this process; the next one gets it.
            runCatching { store.deleteProfile(name) }.onFailure { Log.i(TAG, "profile kept for now", it) }
        }
    }

    /** The private profile [webView] uses, or null for a normal tab's. */
    fun of(webView: WebView): String? = (webView as? TobiraWebView)?.privateProfile

    fun cookieManager(privateProfile: String?): CookieManager =
        if (privateProfile == null) {
            CookieManager.getInstance()
        } else {
            checkNotNull(cookieManagers[privateProfile]) { "Private profile has ended" }
        }

    fun webStorage(privateProfile: String?): WebStorage =
        if (privateProfile == null) {
            WebStorage.getInstance()
        } else {
            checkNotNull(ProfileStore.getInstance().getProfile(privateProfile)).webStorage
        }

    /**
     * Cookies to send to [url] on behalf of a tab. With a [privateProfile] never null, but empty if
     * there are none, so that nobody goes on to try the normal tabs' cookies. Any thread.
     */
    fun cookieFor(url: String, privateProfile: String?): String? =
        if (privateProfile == null) {
            CookieManager.getInstance().getCookie(url)
        } else {
            cookieManagers[privateProfile]?.getCookie(url).orEmpty()
        }

    private class FilteringServiceWorkerClient(private val filter: RequestFilter) : ServiceWorkerClient() {
        override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
            // No page to ask; the referrer is the closest there is.
            val page = request.requestHeaders.orEmpty().entries
                .firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
            return if (filter.shouldBlock(page, request)) {
                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            } else {
                null
            }
        }
    }

    private const val TAG = "PrivateProfiles"
}
