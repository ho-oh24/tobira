package io.github.hooh24.tobira.browser

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabThumbnailFormatTest {

    @Test
    fun keepsUrlAndImage() {
        val image = ByteArray(300) { it.toByte() }

        val decoded = TabThumbnailFormat.decode(TabThumbnailFormat.encode("https://例え.jp/a", image))!!

        assertEquals("https://例え.jp/a", decoded.url)
        assertArrayEquals(image, decoded.image)
    }

    @Test
    fun refusesDataWithoutAnImage() {
        assertNull(TabThumbnailFormat.decode(ByteArray(0)))
        assertNull(TabThumbnailFormat.decode(ByteArray(4)))
        assertNull(TabThumbnailFormat.decode(TabThumbnailFormat.encode("https://a.jp", ByteArray(0))))
        assertNull("negative URL size", TabThumbnailFormat.decode(ByteArray(20) { -1 }))
        assertNull("URL size past the end", TabThumbnailFormat.decode(byteArrayOf(0, 0, 1, 0, 1, 2)))
    }

    @Test
    fun scalesDownKeepingTheAspectRatio() {
        assertEquals(540 to 1000, TabThumbnailFormat.scaledSize(1080, 2000))
        assertEquals(960 to 320, TabThumbnailFormat.scaledSize(2400, 800))
        assertEquals("never enlarged", 300 to 400, TabThumbnailFormat.scaledSize(300, 400))
        assertEquals(960 to 1, TabThumbnailFormat.scaledSize(5000, 1))
    }
}
