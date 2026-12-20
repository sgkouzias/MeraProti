package com.dayone.app.data.backup

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.dayone.app.DayOneApplication
import com.dayone.app.domain.backup.AutoBackupRunResult

/**
 * Offline periodic worker writing `meraproti_autobackup_*.zip` to the user-selected SAF directory
 * when data has changed since the last backup. Never displays notifications or accesses network.
 */
class AutoBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DayOneApplication ?: return Result.failure()
        Log.i(TAG, "AutoBackupWorker starting (attempt=$runAttemptCount)")
        val runResult = app.container.autoBackupExecutor.runBackup(force = false)
        when (runResult) {
            is AutoBackupRunResult.Success -> Log.i(
                TAG,
                "AutoBackupWorker completed: Success (hasWarning=${runResult.rotationWarning != null}, attempt=$runAttemptCount)",
            )
            is AutoBackupRunResult.Skipped -> Log.i(
                TAG,
                "AutoBackupWorker completed: Skipped (attempt=$runAttemptCount)",
            )
            is AutoBackupRunResult.Error -> Log.w(
                TAG,
                "AutoBackupWorker completed: Error(retryable=${runResult.isRetryable}, permissionRevoked=${runResult.isPermissionRevoked}, attempt=$runAttemptCount)",
            )
        }
        return resolveAutoBackupWorkResult(
            runResult = runResult,
            runAttemptCount = runAttemptCount,
        )
    }

    companion object {
        const val MAX_RETRY_ATTEMPTS = 3
        private const val TAG = "MeraProtiAutoBackup"
    }
}

/**
 * Maps an [AutoBackupRunResult] and current [runAttemptCount] to a WorkManager outcome:
 * transient I/O errors retry up to [maxRetryAttempts] with backoff; revoked permissions or
 * permanent errors fail immediately without looping.
 */
internal fun resolveAutoBackupWorkResult(
    runResult: AutoBackupRunResult,
    runAttemptCount: Int,
    maxRetryAttempts: Int = AutoBackupWorker.MAX_RETRY_ATTEMPTS,
): ListenableWorker.Result = when (runResult) {
    is AutoBackupRunResult.Success,
    is AutoBackupRunResult.Skipped,
    -> ListenableWorker.Result.success()

    is AutoBackupRunResult.Error -> {
        if (runResult.isRetryable && !runResult.isPermissionRevoked && runAttemptCount < maxRetryAttempts) {
            ListenableWorker.Result.retry()
        } else {
            ListenableWorker.Result.failure()
        }
    }
}
