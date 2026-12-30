package com.dayone.app.data.sync

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dayone.app.domain.sync.DriveSyncSettings
import com.dayone.app.domain.sync.SyncSettingsStore
import com.dayone.app.domain.sync.SyncUuidGenerator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.driveSyncSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "drive_sync_settings",
    corruptionHandler = DataStoreSyncSettingsStore.createCorruptionHandler(),
)

/**
 * Preferences DataStore backing opt-in Google Drive SAF sync settings (`drive_sync_settings`),
 * kept strictly separate from `backup_settings`. Excluded from Android auto-backup rules so
 * per-device UUIDs and SAF document grants never transfer across devices.
 */
class DataStoreSyncSettingsStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : SyncSettingsStore {

    constructor(context: Context) : this(context.applicationContext.driveSyncSettingsDataStore)

    override fun observeSettings(): Flow<DriveSyncSettings> =
        dataStore.data
            .catch { error ->
                if (error is IOException || error is CorruptionException) {
                    emit(corruptedSnapshot())
                } else {
                    throw error
                }
            }
            .map { prefs -> prefs.toDriveSyncSettings() }

    override suspend fun getSettings(): DriveSyncSettings = observeSettings().first()

    override suspend fun getOrCreateDeviceId(): String {
        var resolved = ""
        dataStore.edit { prefs ->
            val existing = prefs[KEY_DEVICE_ID]?.takeIf { it.isNotBlank() }
            if (existing != null) {
                resolved = existing
            } else {
                val created = SyncUuidGenerator.randomUuid()
                prefs[KEY_DEVICE_ID] = created
                resolved = created
            }
        }
        return resolved
    }

    override suspend fun setLinkedFile(uri: String, displayName: String, enableSync: Boolean) {
        dataStore.edit { prefs ->
            val previousUri = prefs[KEY_SYNC_FILE_URI]
            prefs[KEY_SYNC_FILE_URI] = uri
            prefs[KEY_SYNC_FILE_DISPLAY_NAME] = displayName
            prefs[KEY_SYNC_ENABLED] = enableSync
            prefs[KEY_IS_PERMISSION_REVOKED] = false
            prefs.remove(KEY_LAST_SYNC_ERROR)
            if (previousUri != uri) {
                prefs[KEY_HAS_COMPLETED_FIRST_SYNC] = false
            }
            if (prefs[KEY_DEVICE_ID].isNullOrBlank()) {
                prefs[KEY_DEVICE_ID] = SyncUuidGenerator.randomUuid()
            }
        }
    }

    override suspend fun setSyncEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SYNC_ENABLED] = enabled
            if (!enabled) {
                prefs.remove(KEY_LAST_SYNC_ERROR)
                prefs[KEY_IS_PERMISSION_REVOKED] = false
                prefs[KEY_HAS_PENDING_LOCAL_CHANGES] = false
            }
        }
    }

    override suspend fun markPendingLocalChanges(pending: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HAS_PENDING_LOCAL_CHANGES] = pending
        }
    }

    override suspend fun recordSyncSuccess(epochMs: Long, markFirstSyncCompleted: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_SYNC_SUCCESS_MS] = maxOf(prefs[KEY_LAST_SYNC_SUCCESS_MS] ?: 0L, epochMs)
            prefs[KEY_LAST_SYNC_ATTEMPT_MS] = maxOf(prefs[KEY_LAST_SYNC_ATTEMPT_MS] ?: 0L, epochMs)
            prefs.remove(KEY_LAST_SYNC_ERROR)
            prefs[KEY_IS_PERMISSION_REVOKED] = false
            prefs[KEY_HAS_PENDING_LOCAL_CHANGES] = false
            if (markFirstSyncCompleted) {
                prefs[KEY_HAS_COMPLETED_FIRST_SYNC] = true
            }
        }
    }

    override suspend fun recordSyncFailure(
        attemptEpochMs: Long,
        errorMessage: String,
        permissionRevoked: Boolean,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_SYNC_ATTEMPT_MS] = maxOf(prefs[KEY_LAST_SYNC_ATTEMPT_MS] ?: 0L, attemptEpochMs)
            prefs[KEY_LAST_SYNC_ERROR] = errorMessage
            prefs[KEY_IS_PERMISSION_REVOKED] = permissionRevoked
        }
    }

    override suspend fun clearSyncError() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_LAST_SYNC_ERROR)
            prefs[KEY_IS_PERMISSION_REVOKED] = false
        }
    }

    override suspend fun clearOnAppReset() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
    }

    private fun Preferences.toDriveSyncSettings(): DriveSyncSettings = DriveSyncSettings(
        deviceId = this[KEY_DEVICE_ID].orEmpty(),
        syncEnabled = this[KEY_SYNC_ENABLED] ?: false,
        syncFileUri = this[KEY_SYNC_FILE_URI]?.takeIf { it.isNotBlank() },
        syncFileDisplayName = this[KEY_SYNC_FILE_DISPLAY_NAME]?.takeIf { it.isNotBlank() },
        hasCompletedFirstSync = this[KEY_HAS_COMPLETED_FIRST_SYNC] ?: false,
        lastSyncSuccessEpochMs = this[KEY_LAST_SYNC_SUCCESS_MS] ?: 0L,
        lastSyncAttemptEpochMs = this[KEY_LAST_SYNC_ATTEMPT_MS] ?: 0L,
        lastSyncError = this[KEY_LAST_SYNC_ERROR]?.takeIf { it.isNotBlank() },
        isPermissionRevoked = this[KEY_IS_PERMISSION_REVOKED] ?: false,
        hasPendingLocalChanges = this[KEY_HAS_PENDING_LOCAL_CHANGES] ?: false,
    )

    companion object {
        private val KEY_DEVICE_ID = stringPreferencesKey("device_id")
        private val KEY_SYNC_ENABLED = booleanPreferencesKey("sync_enabled")
        private val KEY_SYNC_FILE_URI = stringPreferencesKey("sync_file_uri")
        private val KEY_SYNC_FILE_DISPLAY_NAME = stringPreferencesKey("sync_file_display_name")
        private val KEY_HAS_COMPLETED_FIRST_SYNC = booleanPreferencesKey("has_completed_first_sync")
        private val KEY_LAST_SYNC_SUCCESS_MS = longPreferencesKey("last_sync_success_epoch_ms")
        private val KEY_LAST_SYNC_ATTEMPT_MS = longPreferencesKey("last_sync_attempt_epoch_ms")
        private val KEY_LAST_SYNC_ERROR = stringPreferencesKey("last_sync_error")
        private val KEY_IS_PERMISSION_REVOKED = booleanPreferencesKey("is_permission_revoked")
        private val KEY_HAS_PENDING_LOCAL_CHANGES = booleanPreferencesKey("has_pending_local_changes")

        internal fun corruptedSnapshot(): Preferences = preferencesOf(
            KEY_SYNC_ENABLED to false,
            KEY_LAST_SYNC_ERROR to "Εντοπίστηκε φθορά στις τοπικές ρυθμίσεις συγχρονισμού. Ενεργοποιήστε ξανά τον συγχρονισμό αν χρειάζεται.",
        )

        internal fun createCorruptionHandler(): ReplaceFileCorruptionHandler<Preferences> =
            ReplaceFileCorruptionHandler { corruptedSnapshot() }
    }
}
