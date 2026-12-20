package com.dayone.app.domain.backup

/**
 * Schedules or cancels periodic offline auto-backup work according to [BackupSettings].
 */
interface BackupScheduler {
    fun syncSchedule(settings: BackupSettings)
    /**
     * Ensures periodic work is scheduled without replacing or resetting an existing schedule
     * (used on app startup so cold starts never re-trigger immediate backups).
     */
    fun ensureScheduled(settings: BackupSettings) {
        syncSchedule(settings)
    }
    fun cancelScheduledAutoBackup()
}
