package com.dayone.app.ui.theme

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable

/** Fully transparent scrim allowing edge-to-edge content behind the system status/gesture bars. */
const val DAY_ONE_TRANSPARENT_SCRIM: Int = 0x00000000

/** Light navigation bar contrast scrim used on legacy 3-button navigation / pre-Android 10 devices. */
const val DAY_ONE_LIGHT_NAV_SCRIM: Int = 0xE6FFFFFF.toInt()

/** Dark navigation bar contrast scrim used on legacy 3-button navigation / pre-Android 10 devices. */
const val DAY_ONE_DARK_NAV_SCRIM: Int = 0x801B1B1B.toInt()

/**
 * Builds the edge-to-edge status bar style synchronized with the app's light/dark theme toggle.
 * Uses [SystemBarStyle.auto] so Android 15+ keeps bars transparent while icon contrast follows
 * [darkTheme] even when it overrides the system night mode.
 */
fun createDayOneStatusBarStyle(darkTheme: Boolean): SystemBarStyle = SystemBarStyle.auto(
    lightScrim = DAY_ONE_TRANSPARENT_SCRIM,
    darkScrim = DAY_ONE_TRANSPARENT_SCRIM,
    detectDarkMode = { darkTheme },
)

/**
 * Builds the edge-to-edge navigation bar style synchronized with the app's light/dark theme toggle.
 * Uses [SystemBarStyle.auto] so gesture bars remain transparent and 3-button navigation retains
 * accessible contrast across API 26+.
 */
fun createDayOneNavigationBarStyle(darkTheme: Boolean): SystemBarStyle = SystemBarStyle.auto(
    lightScrim = DAY_ONE_LIGHT_NAV_SCRIM,
    darkScrim = DAY_ONE_DARK_NAV_SCRIM,
    detectDarkMode = { darkTheme },
)

/** Safely unwraps [ContextWrapper] chains to find the hosting [ComponentActivity], if any. */
tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}

/** Horizontal display-cutout insets used across screens in landscape orientation. */
@Composable
fun dayOneHorizontalCutoutInsets(): WindowInsets =
    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)

/** System bars unioned with horizontal display cutouts for custom edge-to-edge screens. */
@Composable
fun dayOneSafeSystemWindowInsets(): WindowInsets =
    WindowInsets.systemBars.union(dayOneHorizontalCutoutInsets())

/** Bottom navigation bar unioned with horizontal display cutouts for custom bottom bars. */
@Composable
fun dayOneBottomBarWindowInsets(): WindowInsets =
    WindowInsets.navigationBars.union(dayOneHorizontalCutoutInsets())

/** Standard scaffold content insets unioned with horizontal display cutouts for Android 15+ edge-to-edge. */
@Composable
fun dayOneScaffoldWindowInsets(): WindowInsets =
    ScaffoldDefaults.contentWindowInsets.union(dayOneHorizontalCutoutInsets())

/** Standard top app bar insets unioned with horizontal display cutouts for Android 15+ edge-to-edge. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun dayOneTopAppBarWindowInsets(): WindowInsets =
    TopAppBarDefaults.windowInsets.union(dayOneHorizontalCutoutInsets())
