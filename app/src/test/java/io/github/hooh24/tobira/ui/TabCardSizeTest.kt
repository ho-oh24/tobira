package io.github.hooh24.tobira.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TabCardSizeTest {

    @Test
    fun keepsThePagesShapeWhenThereIsRoom() {
        assertEquals(TabCardSize(750, 1500), TabCardSize.fit(1000, 2000, maxImageHeight = 1600, minWidth = 400))
    }

    @Test
    fun getsNarrowerWhenTheHeightIsLimited() {
        assertEquals(TabCardSize(500, 1000), TabCardSize.fit(1000, 2000, maxImageHeight = 1000, minWidth = 400))
        assertEquals(TabCardSize(400, 500), TabCardSize.fit(1000, 2000, maxImageHeight = 500, minWidth = 400))
    }

    @Test
    fun survivesTinyAreas() {
        assertEquals(TabCardSize(75, 1), TabCardSize.fit(100, 2000, maxImageHeight = -50, minWidth = 400))
        assertEquals(TabCardSize(1, 1), TabCardSize.fit(1, 1, maxImageHeight = 10, minWidth = 400))
    }
}
