package com.dayone.app.data.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupScheduler
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.MILLIS_PER_DAY
import java.util.concurrent.TimeUnit

internal data class PeriodicAutoBackupSpec(
    val intervalDays: Int,
    val initialDelayMs: Long,
)

/**
 * Computes the periodic interval and non-zero initial delay for WorkManager auto-backup.
 *
 * Without an explicit `initialDelay`, Android's `PeriodicWorkRequest` fires immediately on first
 * enqueue — which collides with the user tapping "Backup τώρα" right after enabling auto-backup.
 */
internal fun computePeriodicAutoBackupSpec(
    settings: BackupSettings,
    nowEpochMs: Long,
): PeriodicAutoBackupSpec? {
    if (!settings.autoBackupEnabled || settings.autoBackupTreeUri.isNullOrBlank()) {
        return null
    }
    val intervalDays = BackupReminderPolicy.normalizeIntervalDays(settings.autoBackupIntervalDays)
    val intervalMs = intervalDays.toLong() * MILLIS_PER_DAY
    val initialDelayMs = if (settings.lastBackupEpochMs > 0L) {
        val elapsedMs = (nowEpochMs - settings.lastBackupEpochMs).coerceAtLeast(0L)
        if (elapsedMs >= intervalMs) {
            WorkManagerBackupScheduler.OVERDUE_INITIAL_DELAY_MS
        } else {
            (intervalMs - elapsedMs).coerceAtLeast(WorkManagerBackupScheduler.OVERDUE_INITIAL_DELAY_MS)
        }
    } else {
        intervalMs
    }
    return PeriodicAutoBackupSpec(
        intervalDays = intervalDays,
        initialDelayMs = initialDelayMs,
    )
}

/**
 * WorkManager-backed [BackupScheduler] running strictly offline with no network constraint.
 */
class WorkManagerBackupScheduler(
    context: Context,
    private val nowEpochMsProvider: () -> Long = { System.currentTimeMillis() },
) : BackupScheduler {

    private val workManager: WorkManager by lazy {
        WorkManager.getInstance(context.applicationContext)
    }

    override fun syncSchedule(settings: BackupSettings) {
        enqueuePeriodic(settings, ExistingPeriodicWorkPolicy.UPDATE)
    }

    override fun ensureScheduled(settings: BackupSettings) {
        enqueuePeriodic(settings, ExistingPeriodicWorkPolicy.KEEP)
    }

    private fun enqueuePeriodic(
        settings: BackupSettings,
        policy: ExistingPeriodicWorkPolicy,
    ) {
        val spec = computePeriodicAutoBackupSpec(settings, nowEpochMsProvider())
        if (spec == null) {
            cancelScheduledAutoBackup()
            return
        }

        val constraints = Constraints.Builder()
            .setRequiresStorageNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
            repeatInterval = spec.intervalDays.toLong(),
            repeatIntervalTimeUnit = TimeUnit.DAYS,
        )
            .setInitialDelay(spec.initialDelayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS,
            )
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            policy,
            request,
        )
    }

    override fun cancelScheduledAutoBackup() {
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "meraproti_auto_backup_periodic"
        internal const val OVERDUE_INITIAL_DELAY_MS = 15L * 60L * 1000L
    }
}
