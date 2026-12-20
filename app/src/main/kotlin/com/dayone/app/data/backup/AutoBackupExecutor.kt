package com.dayone.app.data.backup

import com.dayone.app.domain.backup.AutoBackupRunResult
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipTooLargeException
import com.dayone.app.domain.backup.SafBackupGateway
import com.dayone.app.domain.backup.SafBackupWriteException
import com.dayone.app.domain.backup.formatAutoBackupZipFileName
import com.dayone.app.domain.backup.resolveRecordedBackupEpochMs
import com.dayone.app.domain.backup.rethrowIfCancellation
import com.dayone.app.domain.backup.runCatchingExceptCancellation
import com.dayone.app.domain.usecase.BackupZipUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * Shared execution coordinator invoked by both [AutoBackupWorker] and the manual
 * "Backup τώρα" UI action. Deduplicates overlapping runs via single-flight coalescing,
 * serializes with manual full backups and restores via [backupMutex], preserves cooperative
 * cancellation, and persists failures/warnings to `lastAutoBackupError` without letting
 * non-cancellation DataStore errors crash the run.
 */
class AutoBackupExecutor(
    private val settingsStore: BackupSettingsStore,
    private val backupZipUseCase: BackupZipUseCase,
    private val safBackupStorage: SafBackupGateway,
    private val backupMutex: Mutex = Mutex(),
    private val onLog: (String) -> Unit = {},
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    private class InFlightRun(
        val deferred: CompletableDeferred<AutoBackupRunResult>,
        val isForced: Boolean,
    )

    private val inFlightLock = Any()
    private var inFlightRun: InFlightRun? = null

    suspend fun runBackup(force: Boolean): AutoBackupRunResult {
        while (true) {
            var ownedRun: InFlightRun? = null
            val activeRun: InFlightRun
            synchronized(inFlightLock) {
                val current = inFlightRun
                if (current != null && !current.deferred.isCompleted) {
                    activeRun = current
                } else {
                    val created = InFlightRun(
                        deferred = CompletableDeferred(),
                        isForced = force,
                    )
                    inFlightRun = created
                    ownedRun = created
                    activeRun = created
                }
            }

            if (ownedRun == null) {
                onLog("Coalescing overlapping auto-backup request (force=$force, leaderForced=${activeRun.isForced})")
                val joined = try {
                    activeRun.deferred.await()
                } catch (e: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    continue
                }
                if (force && !activeRun.isForced && joined is AutoBackupRunResult.Skipped) {
                    continue
                }
                return joined
            }

            val myRun = ownedRun
            try {
                val result = executeSerializedBackup(force = myRun.isForced)
                myRun.deferred.complete(result)
                return result
            } catch (e: CancellationException) {
                myRun.deferred.cancel(e)
                throw e
            } catch (t: Throwable) {
                myRun.deferred.completeExceptionally(t)
                throw t
            } finally {
                synchronized(inFlightLock) {
                    if (inFlightRun === myRun) {
                        inFlightRun = null
                    }
                }
            }
        }
    }

    private suspend fun executeSerializedBackup(force: Boolean): AutoBackupRunResult = backupMutex.withLock {
        val settings = runCatchingExceptCancellation {
            settingsStore.getSettings()
        }.getOrElse { err ->
            val message = "Αποτυχία ανάγνωσης ρυθμίσεων backup: ${err.message ?: "άγνωστο σφάλμα"}."
            recordErrorBestEffort(message)
            return@withLock AutoBackupRunResult.Error(
                message = message,
                isRetryable = err is IOException,
                isPermissionRevoked = false,
            )
        }

        val treeUri = settings.autoBackupTreeUri
        if (treeUri.isNullOrBlank()) {
            val message = "Δεν έχει επιλεγεί φάκελος SAF για αυτόματο backup."
            if (force) {
                recordErrorBestEffort(message)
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
        val snapshot = runCatchingExceptCancellation {
            backupZipUseCase.createBackupZipSnapshot(snapshotEpochMs = now)
        }.getOrElse { err ->
            val message = if (err is BackupZipTooLargeException) {
                err.message ?: "Το πλήρες αντίγραφο (.zip) υπερβαίνει το μέγιστο επιτρεπτό όριο μεγέθους."
            } else {
                "Αποτυχία δημιουργίας backup (.zip): ${err.message ?: "άγνωστο σφάλμα"}."
            }
            recordErrorBestEffort(message)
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
                val recordResult = runCatchingExceptCancellation {
                    val latestDataChange = settingsStore.getSettings().lastDataChangeEpochMs
                    val recordedEpochMs = resolveRecordedBackupEpochMs(
                        snapshotEpochMs = snapshot.snapshotEpochMs,
                        capturedDataChangeEpochMs = snapshot.capturedDataChangeEpochMs,
                        latestDataChangeEpochMs = latestDataChange,
                    )
                    settingsStore.recordBackupSuccess(epochMs = recordedEpochMs, clearAutoBackupError = true)
                }
                if (recordResult.isFailure) {
                    val err = recordResult.exceptionOrNull()!!
                    val message = "Το backup αποθηκεύτηκε (${writeResult.fileName}), αλλά απέτυχε η ενημέρωση των τοπικών ρυθμίσεων backup: ${err.message ?: "άγνωστο σφάλμα"}."
                    recordErrorBestEffort(message)
                    return@withLock AutoBackupRunResult.Error(
                        message = message,
                        isRetryable = err is IOException,
                        isPermissionRevoked = false,
                    )
                }
                if (writeResult.rotationWarning != null) {
                    recordErrorBestEffort(writeResult.rotationWarning)
                }
                AutoBackupRunResult.Success(
                    fileName = writeResult.fileName,
                    rotationWarning = writeResult.rotationWarning,
                )
            },
            onFailure = { err ->
                err.rethrowIfCancellation()
                val message = err.message ?: "Αποτυχία αποθήκευσης backup στον επιλεγμένο φάκελο."
                val isRetryable = when (err) {
                    is SafBackupWriteException -> err.isRetryable
                    is IOException -> true
                    else -> false
                }
                val isPermissionRevoked = (err as? SafBackupWriteException)?.isPermissionRevoked == true
                recordErrorBestEffort(message)
                AutoBackupRunResult.Error(
                    message = message,
                    isRetryable = isRetryable,
                    isPermissionRevoked = isPermissionRevoked,
                )
            },
        )
    }

    private suspend fun recordErrorBestEffort(message: String) {
        runCatchingExceptCancellation {
            settingsStore.setLastAutoBackupError(message)
        }
    }
}
