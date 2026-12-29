package io.github.hooh24.tobira.browser

import android.Manifest
import android.webkit.PermissionRequest
import androidx.annotation.StringRes
import io.github.hooh24.tobira.R
import java.net.URI

/**
 * What a site can be allowed to use (#86). [id] is stored on disk. Any one of [androidPermissions]
 * is enough, so an approximate location will do; they are asked for together.
 */
enum class SitePermission(
    val id: String,
    @StringRes val label: Int,
    /** [label] for use inside a sentence. */
    @StringRes val inlineLabel: Int,
    val androidPermissions: List<String>,
) {
    CAMERA(
        "camera",
        R.string.site_permission_camera,
        R.string.site_permission_camera_inline,
        listOf(Manifest.permission.CAMERA),
    ),
    MICROPHONE(
        "microphone",
        R.string.site_permission_microphone,
        R.string.site_permission_microphone_inline,
        listOf(Manifest.permission.RECORD_AUDIO),
    ),
    LOCATION(
        "location",
        R.string.site_permission_location,
        R.string.site_permission_location_inline,
        listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
    ),
    ;

    companion object {
        /**
         * What a [PermissionRequest] for [resources] needs, or empty if it cannot be allowed because
         * it includes anything else (protected media, MIDI). WebView denies a request that is not
         * granted in full, so there is no point in asking about the rest of it.
         */
        fun forWebResources(resources: Array<String>): Set<SitePermission> =
            resources.map { resource ->
                when (resource) {
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> CAMERA
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> MICROPHONE
                    else -> return emptySet()
                }
            }.toSet()
    }
}

/** The user's remembered answers, by origin as given by [SiteOrigin.secureOrNull]. */
interface SitePermissionMemory {
    /** Null if the user has not decided. */
    fun isAllowed(origin: String, permission: SitePermission): Boolean?
    fun remember(origin: String, permission: SitePermission, allowed: Boolean)
}

object SiteOrigin {
    private val LOOPBACK_V4 = Regex("""127(\.\d{1,3}){3}""")

    /** [raw] as "scheme://host[:port]", or null unless it is https or this device itself. */
    fun secureOrNull(raw: String?): String? {
        val url = runCatching { URI(raw.orEmpty().trim()).toURL() }.getOrNull() ?: return null
        val scheme = url.protocol.lowercase()
        val host = url.host.orEmpty().lowercase()
        if (host.isEmpty() || url.userInfo != null) return null
        if (scheme != "https" && !(scheme == "http" && isLoopback(host))) return null
        val port = url.port.takeIf { it != -1 && it != url.defaultPort }
        return "$scheme://$host" + if (port != null) ":$port" else ""
    }

    private fun isLoopback(host: String): Boolean =
        host == "localhost" || host.endsWith(".localhost") || host == "[::1]" || LOOPBACK_V4.matches(host)
}
