package io.github.hooh24.tobira.browser

import android.webkit.PermissionRequest
import io.github.hooh24.tobira.storage.SitePermissionStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SitePermissionTest {

    @Test
    fun mapsCameraAndMicrophoneOnly() {
        val camera = PermissionRequest.RESOURCE_VIDEO_CAPTURE
        val microphone = PermissionRequest.RESOURCE_AUDIO_CAPTURE
        assertEquals(
            setOf(SitePermission.CAMERA, SitePermission.MICROPHONE),
            SitePermission.forWebResources(arrayOf(camera, microphone)),
        )
        for (other in listOf(PermissionRequest.RESOURCE_MIDI_SYSEX, PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)) {
            assertEquals(emptySet<SitePermission>(), SitePermission.forWebResources(arrayOf(other)))
            assertEquals(emptySet<SitePermission>(), SitePermission.forWebResources(arrayOf(camera, other)))
        }
        assertEquals(emptySet<SitePermission>(), SitePermission.forWebResources(emptyArray()))
    }

    @Test
    fun normalizesSecureOrigins() {
        assertEquals("https://example.com", SiteOrigin.secureOrNull("https://Example.com/"))
        assertEquals("https://example.com", SiteOrigin.secureOrNull("https://example.com:443"))
        assertEquals("https://example.com:8443", SiteOrigin.secureOrNull("https://example.com:8443/"))
        assertEquals("https://a_b.example.com", SiteOrigin.secureOrNull("https://a_b.example.com/"))
        assertEquals("http://localhost:3000", SiteOrigin.secureOrNull("http://localhost:3000/"))
        assertEquals("http://127.0.0.1", SiteOrigin.secureOrNull("http://127.0.0.1/"))
        assertEquals("http://[::1]", SiteOrigin.secureOrNull("http://[::1]:80/"))
    }

    @Test
    fun rejectsOtherOrigins() {
        val rejected = listOf(
            null, "", "null", "about:blank", "file:///", "content://app/page.html", "data:text/html,x",
            "http://example.com/", "http://localhost.example.com/", "http://127.0.0.1.example.com/",
            "https://", "https://example.com@evil.test/",
        )
        for (raw in rejected) assertNull(raw, SiteOrigin.secureOrNull(raw))
    }

    @Test
    fun listsStoredEntriesByHost() {
        val stored = mapOf(
            SitePermissionStore.keyOf("https://b.test", SitePermission.LOCATION) to false,
            SitePermissionStore.keyOf("https://b.test", SitePermission.CAMERA) to true,
            SitePermissionStore.keyOf("https://a.test:8443", SitePermission.MICROPHONE) to true,
            "unknown https://a.test" to true,
            SitePermissionStore.keyOf("https://c.test", SitePermission.CAMERA) to "damaged",
        )
        assertEquals(
            listOf(
                SitePermissionStore.Entry("https://a.test:8443", SitePermission.MICROPHONE, true),
                SitePermissionStore.Entry("https://b.test", SitePermission.CAMERA, true),
                SitePermissionStore.Entry("https://b.test", SitePermission.LOCATION, false),
            ),
            SitePermissionStore.entriesOf(stored),
        )
    }
}
