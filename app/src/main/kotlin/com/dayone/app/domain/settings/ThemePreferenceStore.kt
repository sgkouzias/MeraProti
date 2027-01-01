package com.dayone.app.domain.settings

import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract for the user's manual light/dark theme override across cold starts.
 *
 * A `null` value means follow the system theme.
 */
interface ThemePreferenceStore {
    fun observeDarkThemeOverride(): Flow<Boolean?>
    suspend fun getDarkThemeOverride(): Boolean?
    suspend fun setDarkThemeOverride(isDark: Boolean?)
}
