package com.dayone.app.domain.sync

import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract for opt-in cloud SAF record sync settings (`meraproti-sync.json`,
 * excluding photos), stable per-device UUID, and sync status indicators — kept strictly separate
 * from full `.zip` backup DataStore settings.
 */
interface SyncSettingsStore {
    fun observeSettings(): Flow<DriveSyncSettings>
    suspend fun getSettings(): DriveSyncSettings
    /** Returns the persisted stable device UUID, generating and saving a random UUID v4 once. */
    suspend fun getOrCreateDeviceId(): String
    suspend fun setLinkedFile(uri: String, displayName: String, enableSync: Boolean = true)
    suspend fun setSyncEnabled(enabled: Boolean)
    suspend fun markPendingLocalChanges(pending: Boolean)
    suspend fun recordSyncSuccess(epochMs: Long, markFirstSyncCompleted: Boolean)
    suspend fun recordSyncFailure(attemptEpochMs: Long, errorMessage: String, permissionRevoked: Boolean)
    suspend fun clearSyncError()
    /** Clears all local sync preferences (disables sync, forgets URI) without touching Drive. */
    suspend fun clearOnAppReset()
}
