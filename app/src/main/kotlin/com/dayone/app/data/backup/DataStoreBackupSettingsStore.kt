package com.dayone.app.data.backup

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dayone.app.domain.backup.BackupAppSettingsSnapshot
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.BackupSettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.backupSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "backup_settings",
    corruptionHandler = DataStoreBackupSettingsStore.createCorruptionHandler(),
)

/**
 * Preferences DataStore implementation of [BackupSettingsStore].
 *
 * Updates `lastDataChangeEpochMs` whenever reminder/auto-backup settings change, keeps
 * `recordBackupSuccess`, `snoozeReminderUntil`, and `setLastAutoBackupError` free of dirty-flag
 * bumps, and surfaces corruption explicitly via `settingsCorrupted` and `lastAutoBackupError`
 * rather than silently reverting to "normal" disabled defaults.
 */
class DataStoreBackupSettingsStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : BackupSettingsStore {

    constructor(context: Context) : this(context.applicationContext.backupSettingsDataStore)

    override fun observeSettings(): Flow<BackupSettings> =
        dataStore.data
            .catch { error ->
                if (error is IOException || error is CorruptionException) {
                    emit(corruptedPreferencesSnapshot())
                } else {
                    throw error
                }
            }
            .map { prefs -> prefs.toBackupSettings() }

    override suspend fun getSettings(): BackupSettings = observeSettings().first()

    override suspend fun recordDataChanged(epochMs: Long) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_LAST_DATA_CHANGE] ?: 0L
            prefs[KEY_LAST_DATA_CHANGE] = maxOf(current, epochMs)
        }
    }

    override suspend fun recordBackupSuccess(epochMs: Long, clearAutoBackupError: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_LAST_BACKUP] ?: 0L
            prefs[KEY_LAST_BACKUP] = maxOf(current, epochMs)
            prefs[KEY_REMINDER_SNOOZED_UNTIL] = 0L
            if (clearAutoBackupError) {
                prefs.remove(KEY_LAST_AUTO_BACKUP_ERROR)
                prefs.remove(KEY_SETTINGS_CORRUPTED)
            }
        }
    }

    override suspend fun setReminderEnabled(enabled: Boolean, nowEpochMs: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_REMINDER_ENABLED] = enabled
            if (!enabled) {
                prefs[KEY_REMINDER_SNOOZED_UNTIL] = 0L
            }
            val current = prefs[KEY_LAST_DATA_CHANGE] ?: 0L
            prefs[KEY_LAST_DATA_CHANGE] = maxOf(current, nowEpochMs)
        }
    }

    override suspend fun setReminderIntervalDays(days: Int, nowEpochMs: Long) {
        val normalized = BackupReminderPolicy.normalizeIntervalDays(days)
        dataStore.edit { prefs ->
            prefs[KEY_REMINDER_INTERVAL_DAYS] = normalized
            val current = prefs[KEY_LAST_DATA_CHANGE] ?: 0L
            prefs[KEY_LAST_DATA_CHANGE] = maxOf(current, nowEpochMs)
        }
    }

    override suspend fun snoozeReminderUntil(untilEpochMs: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_REMINDER_SNOOZED_UNTIL] = untilEpochMs
        }
    }

    override suspend fun setAutoBackupEnabled(enabled: Boolean, nowEpochMs: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_BACKUP_ENABLED] = enabled
            val current = prefs[KEY_LAST_DATA_CHANGE] ?: 0L
            prefs[KEY_LAST_DATA_CHANGE] = maxOf(current, nowEpochMs)
        }
    }

    override suspend fun setAutoBackupIntervalDays(days: Int, nowEpochMs: Long) {
        val normalized = BackupReminderPolicy.normalizeIntervalDays(days)
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_BACKUP_INTERVAL_DAYS] = normalized
            val current = prefs[KEY_LAST_DATA_CHANGE] ?: 0L
            prefs[KEY_LAST_DATA_CHANGE] = maxOf(current, nowEpochMs)
        }
    }

    override suspend fun setAutoBackupFolder(treeUri: String?, displayName: String?) {
        dataStore.edit { prefs ->
            if (treeUri.isNullOrBlank()) {
                prefs.remove(KEY_AUTO_BACKUP_TREE_URI)
                prefs.remove(KEY_AUTO_BACKUP_FOLDER_NAME)
                prefs[KEY_AUTO_BACKUP_ENABLED] = false
            } else {
                prefs[KEY_AUTO_BACKUP_TREE_URI] = treeUri
                if (displayName.isNullOrBlank()) {
                    prefs.remove(KEY_AUTO_BACKUP_FOLDER_NAME)
                } else {
                    prefs[KEY_AUTO_BACKUP_FOLDER_NAME] = displayName
                }
                prefs.remove(KEY_LAST_AUTO_BACKUP_ERROR)
                prefs.remove(KEY_SETTINGS_CORRUPTED)
            }
        }
    }

    override suspend fun setLastAutoBackupError(errorMessage: String?) {
        dataStore.edit { prefs ->
            if (errorMessage.isNullOrBlank()) {
                prefs.remove(KEY_LAST_AUTO_BACKUP_ERROR)
                prefs.remove(KEY_SETTINGS_CORRUPTED)
            } else {
                prefs[KEY_LAST_AUTO_BACKUP_ERROR] = errorMessage
            }
        }
    }

    override suspend fun applyRestoredSettings(
        snapshot: BackupAppSettingsSnapshot,
        nowEpochMs: Long,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_REMINDER_ENABLED] = snapshot.reminderEnabled
            prefs[KEY_REMINDER_INTERVAL_DAYS] =
                BackupReminderPolicy.normalizeIntervalDays(snapshot.reminderIntervalDays)
            prefs[KEY_AUTO_BACKUP_INTERVAL_DAYS] =
                BackupReminderPolicy.normalizeIntervalDays(snapshot.autoBackupIntervalDays)
            val hasLocalTreeUri = !prefs[KEY_AUTO_BACKUP_TREE_URI].isNullOrBlank()
            prefs[KEY_AUTO_BACKUP_ENABLED] = hasLocalTreeUri && snapshot.autoBackupEnabled
            val currentDataChange = prefs[KEY_LAST_DATA_CHANGE] ?: 0L
            prefs[KEY_LAST_DATA_CHANGE] = maxOf(currentDataChange, nowEpochMs)
        }
    }

    override suspend fun restoreExactSettings(snapshot: BackupSettings) {
        dataStore.edit { prefs ->
            prefs.clear()
            if (snapshot.lastBackupEpochMs > 0L) {
                prefs[KEY_LAST_BACKUP] = snapshot.lastBackupEpochMs
            }
            if (snapshot.lastDataChangeEpochMs > 0L) {
                prefs[KEY_LAST_DATA_CHANGE] = snapshot.lastDataChangeEpochMs
            }
            prefs[KEY_REMINDER_ENABLED] = snapshot.reminderEnabled
            prefs[KEY_REMINDER_INTERVAL_DAYS] =
                BackupReminderPolicy.normalizeIntervalDays(snapshot.reminderIntervalDays)
            if (snapshot.reminderSnoozedUntilEpochMs > 0L) {
                prefs[KEY_REMINDER_SNOOZED_UNTIL] = snapshot.reminderSnoozedUntilEpochMs
            }
            prefs[KEY_AUTO_BACKUP_ENABLED] = snapshot.autoBackupEnabled
            val treeUri = snapshot.autoBackupTreeUri?.takeIf { it.isNotBlank() }
            if (treeUri != null) {
                prefs[KEY_AUTO_BACKUP_TREE_URI] = treeUri
            }
            val folderName = snapshot.autoBackupFolderDisplayName?.takeIf { it.isNotBlank() }
            if (folderName != null) {
                prefs[KEY_AUTO_BACKUP_FOLDER_NAME] = folderName
            }
            prefs[KEY_AUTO_BACKUP_INTERVAL_DAYS] =
                BackupReminderPolicy.normalizeIntervalDays(snapshot.autoBackupIntervalDays)
            val lastError = snapshot.lastAutoBackupError?.takeIf { it.isNotBlank() }
            if (lastError != null) {
                prefs[KEY_LAST_AUTO_BACKUP_ERROR] = lastError
            }
            if (snapshot.settingsCorrupted) {
                prefs[KEY_SETTINGS_CORRUPTED] = true
            }
        }
    }

    override suspend fun onAllDataReset() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
    }

    private fun Preferences.toBackupSettings(): BackupSettings = BackupSettings(
        lastBackupEpochMs = this[KEY_LAST_BACKUP] ?: 0L,
        lastDataChangeEpochMs = this[KEY_LAST_DATA_CHANGE] ?: 0L,
        reminderEnabled = this[KEY_REMINDER_ENABLED] ?: false,
        reminderIntervalDays = BackupReminderPolicy.normalizeIntervalDays(
            this[KEY_REMINDER_INTERVAL_DAYS] ?: 7,
        ),
        reminderSnoozedUntilEpochMs = this[KEY_REMINDER_SNOOZED_UNTIL] ?: 0L,
        autoBackupEnabled = this[KEY_AUTO_BACKUP_ENABLED] ?: false,
        autoBackupTreeUri = this[KEY_AUTO_BACKUP_TREE_URI]?.takeIf { it.isNotBlank() },
        autoBackupFolderDisplayName = this[KEY_AUTO_BACKUP_FOLDER_NAME]?.takeIf { it.isNotBlank() },
        autoBackupIntervalDays = BackupReminderPolicy.normalizeIntervalDays(
            this[KEY_AUTO_BACKUP_INTERVAL_DAYS] ?: 7,
        ),
        lastAutoBackupError = this[KEY_LAST_AUTO_BACKUP_ERROR]?.takeIf { it.isNotBlank() },
        settingsCorrupted = this[KEY_SETTINGS_CORRUPTED] ?: false,
    )

    companion object {
        const val CORRUPTION_WARNING_MESSAGE =
            "Εντοπίστηκε φθορά στις τοπικές ρυθμίσεις backup και έγινε επαναφορά τους. Ελέγξτε την υπενθύμιση και επιλέξτε ξανά φάκελο αυτόματου backup αν χρειάζεται."

        private val KEY_LAST_BACKUP = longPreferencesKey("last_backup_epoch_ms")
        private val KEY_LAST_DATA_CHANGE = longPreferencesKey("last_data_change_epoch_ms")
        private val KEY_REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        private val KEY_REMINDER_INTERVAL_DAYS = intPreferencesKey("reminder_interval_days")
        private val KEY_REMINDER_SNOOZED_UNTIL = longPreferencesKey("reminder_snoozed_until_epoch_ms")
        private val KEY_AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        private val KEY_AUTO_BACKUP_TREE_URI = stringPreferencesKey("auto_backup_tree_uri")
        private val KEY_AUTO_BACKUP_FOLDER_NAME = stringPreferencesKey("auto_backup_folder_display_name")
        private val KEY_AUTO_BACKUP_INTERVAL_DAYS = intPreferencesKey("auto_backup_interval_days")
        private val KEY_LAST_AUTO_BACKUP_ERROR = stringPreferencesKey("last_auto_backup_error")
        private val KEY_SETTINGS_CORRUPTED = booleanPreferencesKey("settings_corrupted")

        internal fun corruptedPreferencesSnapshot(): Preferences = preferencesOf(
            KEY_SETTINGS_CORRUPTED to true,
            KEY_LAST_AUTO_BACKUP_ERROR to CORRUPTION_WARNING_MESSAGE,
        )

        internal fun createCorruptionHandler(): ReplaceFileCorruptionHandler<Preferences> =
            ReplaceFileCorruptionHandler {
                corruptedPreferencesSnapshot()
            }
    }
}
