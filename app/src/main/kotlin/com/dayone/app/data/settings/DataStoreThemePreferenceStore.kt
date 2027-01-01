package com.dayone.app.data.settings

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.dayone.app.domain.settings.ThemePreferenceStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.uiPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ui_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * Preferences DataStore implementation of [ThemePreferenceStore] persisting the light/dark theme
 * toggle across cold starts without touching Room schema.
 */
class DataStoreThemePreferenceStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : ThemePreferenceStore {

    constructor(context: Context) : this(context.applicationContext.uiPreferencesDataStore)

    override fun observeDarkThemeOverride(): Flow<Boolean?> =
        dataStore.data
            .catch { error ->
                if (error is IOException || error is CorruptionException) {
                    emit(emptyPreferences())
                } else {
                    throw error
                }
            }
            .map { prefs -> prefs[KEY_DARK_THEME_OVERRIDE] }

    override suspend fun getDarkThemeOverride(): Boolean? =
        observeDarkThemeOverride().first()

    override suspend fun setDarkThemeOverride(isDark: Boolean?) {
        dataStore.edit { prefs ->
            if (isDark == null) {
                prefs.remove(KEY_DARK_THEME_OVERRIDE)
            } else {
                prefs[KEY_DARK_THEME_OVERRIDE] = isDark
            }
        }
    }

    companion object {
        private val KEY_DARK_THEME_OVERRIDE = booleanPreferencesKey("dark_theme_override")
    }
}
