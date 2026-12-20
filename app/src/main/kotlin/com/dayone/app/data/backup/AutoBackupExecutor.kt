package com.dayone.app.data.backup

import com.dayone.app.domain.backup.AutoBackupRunResult
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipTooLargeException
import com.dayone.app.domain.backup.SafBackupGateway
import com.dayone.app.domain.backup.SafBackupWriteException
import com.dayone.app.domain.backup.formatAutoBackupZipFileName
import com.dayone.app.domain.backup.resolveRecordedBackupEpochMs
import com.dayone.app.domain.usecase.BackupZipUseCase
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * Shared execution coordinator invoked by both [AutoBackupWorker] and the manual
 * "Backup τώρα" UI action. Serializes runs with manual full backups and restores via [backupMutex]
 * and never throws; failures and rotation warnings are persisted to `lastAutoBackupError`.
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
        val snapshot = runCatching {
            backupZipUseCase.createBackupZipSnapshot(snapshotEpochMs = now)
        }.getOrElse { err ->
            val message = if (err is BackupZipTooLargeException) {
                err.message ?: "Το πλήρες αντίγραφο (.zip) υπερβαίνει το μέγιστο επιτρεπτό όριο μεγέθους."
            } else {
                "Αποτυχία δημιουργίας backup (.zip): ${err.message ?: "άγνωστο σφάλμα"}."
            }
            settingsStore.setLastAutoBackupError(message)
            return@withLock AutoBackupRunResult.Error(
                message = message,
                isRetryable = err is IOException,
                isPermissionRevoked = false,
            )
        }

        val fileName = formatAutoBackupZipFileName(now)
        safBackupStorage.writeZipWithRotation(
            treeUriString = treeUri,
            fileName = fileName,
            zipBytes = snapshot.bytes,
        ).fold(
            onSuccess = { writeResult ->
                val latestDataChange = settingsStore.getSettings().lastDataChangeEpochMs
                val recordedEpochMs = resolveRecordedBackupEpochMs(
                    snapshotEpochMs = snapshot.snapshotEpochMs,
                    capturedDataChangeEpochMs = snapshot.capturedDataChangeEpochMs,
                    latestDataChangeEpochMs = latestDataChange,
                )
                settingsStore.recordBackupSuccess(epochMs = recordedEpochMs, clearAutoBackupError = true)
                if (writeResult.rotationWarning != null) {
                    settingsStore.setLastAutoBackupError(writeResult.rotationWarning)
                }
                AutoBackupRunResult.Success(
                    fileName = writeResult.fileName,
                    rotationWarning = writeResult.rotationWarning,
                )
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
