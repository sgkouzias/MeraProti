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
import java.util.concurrent.TimeUnit

/**
 * WorkManager-backed [BackupScheduler] running strictly offline with no network constraint.
 */
class WorkManagerBackupScheduler(
    context: Context,
) : BackupScheduler {

    private val workManager: WorkManager by lazy {
        WorkManager.getInstance(context.applicationContext)
    }

    override fun syncSchedule(settings: BackupSettings) {
        if (!settings.autoBackupEnabled || settings.autoBackupTreeUri.isNullOrBlank()) {
            cancelScheduledAutoBackup()
            return
        }

        val intervalDays = BackupReminderPolicy.normalizeIntervalDays(settings.autoBackupIntervalDays)
        val constraints = Constraints.Builder()
            .setRequiresStorageNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
            repeatInterval = intervalDays.toLong(),
            repeatIntervalTimeUnit = TimeUnit.DAYS,
        )
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS,
            )
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    override fun cancelScheduledAutoBackup() {
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "meraproti_auto_backup_periodic"
    }
}
