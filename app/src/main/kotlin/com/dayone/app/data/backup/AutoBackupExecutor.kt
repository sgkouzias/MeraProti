package com.dayone.app.data.backup

import com.dayone.app.domain.backup.AutoBackupRunResult
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.SafBackupGateway
import com.dayone.app.domain.backup.SafBackupWriteException
import com.dayone.app.domain.backup.formatAutoBackupZipFileName
import com.dayone.app.domain.usecase.BackupZipUseCase
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * Shared execution coordinator invoked by both [AutoBackupWorker] and the manual
 * "Backup τώρα" UI action. Serializes runs with manual full backups via [backupMutex] and never
 * throws; failures are persisted to `lastAutoBackupError`.
 */
class AutoBackupExecutor(
    private val settingsStore: BackupSettingsStore,
    private val backupZipUseCase: BackupZipUseCase,
    private val safBackupStorage: SafBackupGateway,
    private val backupMutex: Mutex = Mutex(),
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun runBackup(force: Boolean): AutoBackupRunResult = backupMutex.withLock {
        val settings = settingsStore.getSettings()
        val treeUri = settings.autoBackupTreeUri
        if (treeUri.isNullOrBlank()) {
            val message = "Δεν έχει επιλεγεί φάκελος SAF για αυτόματο backup."
            if (force) {
                settingsStore.setLastAutoBackupError(message)
                return@withLock AutoBackupRunResult.Error(message)
            }
            return@withLock AutoBackupRunResult.Skipped(message)
        }

        if (!force && !settings.autoBackupEnabled) {
            return@withLock AutoBackupRunResult.Skipped("Το αυτόματο backup είναι απενεργοποιημένο.")
        }

        if (!force && !BackupReminderPolicy.hasPendingChangesForAutoBackup(settings)) {
            return@withLock AutoBackupRunResult.Skipped("Δεν υπάρχουν νέες αλλαγές από το τελευταίο backup.")
        }

        val now = clockEpochMs()
        val zipBytes = runCatching {
            backupZipUseCase.createBackupZip()
        }.getOrElse { err ->
            val message = "Αποτυχία δημιουργίας backup (.zip): ${err.message ?: "άγνωστο σφάλμα"}."
            settingsStore.setLastAutoBackupError(message)
            return@withLock AutoBackupRunResult.Error(
                message = message,
                isRetryable = err is IOException,
            )
        }

        val fileName = formatAutoBackupZipFileName(now)
        safBackupStorage.writeZipWithRotation(
            treeUriString = treeUri,
            fileName = fileName,
            zipBytes = zipBytes,
        ).fold(
            onSuccess = { writtenName ->
                settingsStore.recordBackupSuccess(epochMs = now, clearAutoBackupError = true)
                AutoBackupRunResult.Success(writtenName)
            },
            onFailure = { err ->
                val message = err.message ?: "Αποτυχία αποθήκευσης backup στον επιλεγμένο φάκελο."
                val isRetryable = when (err) {
                    is SafBackupWriteException -> err.isRetryable
                    is IOException -> true
                    else -> false
                }
                val isPermissionRevoked = (err as? SafBackupWriteException)?.isPermissionRevoked == true
                settingsStore.setLastAutoBackupError(message)
                AutoBackupRunResult.Error(
                    message = message,
                    isRetryable = isRetryable,
                    isPermissionRevoked = isPermissionRevoked,
                )
            },
        )
    }
}
