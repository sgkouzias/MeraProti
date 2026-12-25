package com.dayone.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dayone.app.ui.DayOneApp
import com.dayone.app.ui.theme.DAY_ONE_DARK_NAV_SCRIM
import com.dayone.app.ui.theme.DAY_ONE_LIGHT_NAV_SCRIM
import com.dayone.app.ui.theme.DAY_ONE_TRANSPARENT_SCRIM

/**
 * Single-activity Compose host enabling edge-to-edge rendering and mounting [DayOneApp].
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = DAY_ONE_TRANSPARENT_SCRIM,
                darkScrim = DAY_ONE_TRANSPARENT_SCRIM,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                lightScrim = DAY_ONE_LIGHT_NAV_SCRIM,
                darkScrim = DAY_ONE_DARK_NAV_SCRIM,
            ),
        )
        val appContainer = (application as DayOneApplication).container
        setContent {
            DayOneApp(container = appContainer)
        }
    }
}
