package com.dayone.app.domain.backup

import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract for backup reminder preferences, SAF destination metadata, and
 * data-change / last-backup timestamps.
 */
interface BackupSettingsStore {
    fun observeSettings(): Flow<BackupSettings>
    suspend fun getSettings(): BackupSettings
    suspend fun recordDataChanged(epochMs: Long = System.currentTimeMillis())
    suspend fun recordBackupSuccess(
        epochMs: Long = System.currentTimeMillis(),
        clearAutoBackupError: Boolean = false,
    )
    suspend fun setReminderEnabled(enabled: Boolean, nowEpochMs: Long = System.currentTimeMillis())
    suspend fun setReminderIntervalDays(days: Int, nowEpochMs: Long = System.currentTimeMillis())
    suspend fun snoozeReminderUntil(untilEpochMs: Long)
    suspend fun setAutoBackupEnabled(enabled: Boolean, nowEpochMs: Long = System.currentTimeMillis())
    suspend fun setAutoBackupIntervalDays(days: Int, nowEpochMs: Long = System.currentTimeMillis())
    suspend fun setAutoBackupFolder(treeUri: String?, displayName: String?)
    suspend fun setLastAutoBackupError(errorMessage: String?)
    suspend fun applyRestoredSettings(
        snapshot: BackupAppSettingsSnapshot,
        nowEpochMs: Long = System.currentTimeMillis(),
    )
    /** Atomically restores an exact pre-restore [BackupSettings] snapshot (for rollback). */
    suspend fun restoreExactSettings(snapshot: BackupSettings)
    /** Clears timestamps/errors and disables auto-backup after a full app reset. */
    suspend fun onAllDataReset()
}
