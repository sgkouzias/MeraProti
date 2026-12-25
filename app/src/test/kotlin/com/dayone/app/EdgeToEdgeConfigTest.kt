package com.dayone.app

import com.dayone.app.ui.theme.DAY_ONE_DARK_NAV_SCRIM
import com.dayone.app.ui.theme.DAY_ONE_LIGHT_NAV_SCRIM
import com.dayone.app.ui.theme.DAY_ONE_TRANSPARENT_SCRIM
import com.dayone.app.ui.theme.createDayOneNavigationBarStyle
import com.dayone.app.ui.theme.createDayOneStatusBarStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeToEdgeConfigTest {

    @Test
    fun `edge-to-edge scrim constants define transparent status bar and non-zero nav contrast scrims`() {
        assertEquals(0, DAY_ONE_TRANSPARENT_SCRIM)
        assertTrue("Expected non-zero light nav scrim", DAY_ONE_LIGHT_NAV_SCRIM != 0)
        assertTrue("Expected non-zero dark nav scrim", DAY_ONE_DARK_NAV_SCRIM != 0)
    }

    @Test
    fun `status and navigation bar styles instantiate cleanly for light and dark themes`() {
        val lightStatus = createDayOneStatusBarStyle(darkTheme = false)
        val darkStatus = createDayOneStatusBarStyle(darkTheme = true)
        val lightNav = createDayOneNavigationBarStyle(darkTheme = false)
        val darkNav = createDayOneNavigationBarStyle(darkTheme = true)

        assertNotNull(lightStatus)
        assertNotNull(darkStatus)
        assertNotNull(lightNav)
        assertNotNull(darkNav)
    }
}
