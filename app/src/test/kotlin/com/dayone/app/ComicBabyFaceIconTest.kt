package com.dayone.app

import androidx.compose.ui.unit.dp
import com.dayone.app.ui.components.ComicBabyFaceIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicBabyFaceIconTest {

    @Test
    fun `ComicBabyFaceIcon has expected 24dp viewport, non-empty paths, and cached instance`() {
        val icon = ComicBabyFaceIcon
        assertEquals("ComicBabyFaceIcon", icon.name)
        assertEquals(24.dp, icon.defaultWidth)
        assertEquals(24.dp, icon.defaultHeight)
        assertEquals(24f, icon.viewportWidth, 0.001f)
        assertEquals(24f, icon.viewportHeight, 0.001f)
        assertTrue("Expected vector root to contain icon paths", icon.root.size >= 4)
        assertSame(icon, ComicBabyFaceIcon)
    }
}
