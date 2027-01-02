package com.dayone.app.ui.datamanagement

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dayone.app.data.backup.AutoBackupExecutor
import com.dayone.app.data.local.ExportedArchiveFile
import com.dayone.app.data.sync.SafSyncFileStorage
import com.dayone.app.domain.backup.ArchiveBackupGateway
import com.dayone.app.domain.backup.AutoBackupRunResult
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupScheduler
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipParseResult
import com.dayone.app.domain.backup.BackupZipTooLargeException
import com.dayone.app.domain.backup.DEFAULT_SNOOZE_MILLIS
import com.dayone.app.domain.backup.SafBackupGateway
import com.dayone.app.domain.backup.formatBackupZipFileName
import com.dayone.app.domain.backup.resolveRecordedBackupEpochMs
import com.dayone.app.domain.backup.rethrowIfCancellation
import com.dayone.app.domain.backup.runCatchingExceptCancellation
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import com.dayone.app.domain.spreadsheet.SpreadsheetParseResult
import com.dayone.app.domain.sync.CloudSyncCoordinator
import com.dayone.app.domain.sync.ProfileConflictResolution
import com.dayone.app.domain.sync.SyncRunResult
import com.dayone.app.domain.sync.SyncSettingsStore
import com.dayone.app.domain.usecase.BackupZipUseCase
import com.dayone.app.domain.usecase.ResetAllDataUseCase
import com.dayone.app.domain.usecase.SpreadsheetHistoryUseCase
import com.dayone.app.ui.util.singleViewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates `.xlsx`/`.csv`/`.zip` export, file import parsing, merge/replace confirmation flows,
 * in-app backup reminders, SAF auto-backup scheduling, opt-in cloud SAF record sync
 * (`meraproti-sync.json`, strictly separate from `.zip` backups and excluding photos), and full
 * data reset.
 */
class DataManagementViewModel(
    private val spreadsheetHistoryUseCase: SpreadsheetHistoryUseCase,
    private val archiveBackupManager: ArchiveBackupGateway,
    private val resetAllDataUseCase: ResetAllDataUseCase,
    private val backupSettingsStore: BackupSettingsStore,
    private val backupZipUseCase: BackupZipUseCase,
    private val safBackupStorage: SafBackupGateway,
    private val autoBackupExecutor: AutoBackupExecutor,
    private val backupScheduler: BackupScheduler,
    private val backupMutex: Mutex = Mutex(),
    private val nowEpochMsProvider: () -> Long = { System.currentTimeMillis() },
    private val cloudSyncCoordinator: CloudSyncCoordinator? = null,
    private val syncSettingsStore: SyncSettingsStore? = null,
    private val safSyncFileStorage: SafSyncFileStorage? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DataManagementUiState())
    val uiState: StateFlow<DataManagementUiState> = _uiState.asStateFlow()

    init {
        refreshSummary()
        viewModelScope.launch {
            backupSettingsStore.observeSettings().collect { settings ->
                val now = nowEpochMsProvider()
                _uiState.update { current ->
                    current.copy(
                        backupSettings = settings,
                        showBackupReminder = BackupReminderPolicy.isReminderDue(settings, now),
                        daysSinceLastBackup = BackupReminderPolicy.daysSinceLastBackup(
                            settings.lastBackupEpochMs,
                            now,
                        ),
                    )
                }
            }
        }
        if (syncSettingsStore != null) {
            viewModelScope.launch {
                syncSettingsStore.observeSettings().collect { syncSettings ->
                    _uiState.update { it.copy(driveSyncSettings = syncSettings) }
                }
            }
        }
        if (cloudSyncCoordinator != null) {
            viewModelScope.launch {
                cloudSyncCoordinator.state.collect { runtime ->
                    _uiState.update {
                        it.copy(
                            isDriveSyncing = runtime.isSyncing,
                            pendingProfileConflict = runtime.pendingProfileConflict,
                        )
                    }
                }
            }
        }
    }

    /** Atomically acquires the `isWorking` flag so concurrent button taps cannot overlap work. */
    private fun tryStartWork(clearCleanupWarning: Boolean = false): Boolean {
        while (true) {
            val current = _uiState.value
            if (current.isWorking) return false
            val next = current.copy(
                isWorking = true,
                statusMessage = null,
                errorMessage = null,
                externalBackupCleanupWarning = if (clearCleanupWarning) null else current.externalBackupCleanupWarning,
                pendingExternalBackupCleanupTreeUri = if (clearCleanupWarning) null else current.pendingExternalBackupCleanupTreeUri,
            )
            if (_uiState.compareAndSet(current, next)) return true
        }
    }

    private fun releaseWorkingIfActive() {
        _uiState.update { if (it.isWorking) it.copy(isWorking = false) else it }
    }

    private fun formatZipError(err: Throwable, fallbackPrefix: String): String =
        if (err is BackupZipTooLargeException) {
            err.message ?: "Το πλήρες αντίγραφο (.zip) υπερβαίνει το μέγιστο επιτρεπτό όριο μεγέθους."
        } else {
            "$fallbackPrefix: ${err.message ?: "άγνωστο σφάλμα"}."
        }

    private fun clearPendingImportWithError(message: String) {
        _uiState.update {
            it.copy(
                isWorking = false,
                pendingImport = null,
                pendingBackupZip = null,
                restoreProfileAndSettings = false,
                pendingFileName = null,
                errorMessage = message,
            )
        }
    }

    private fun buildExternalCleanupWarning(reason: String): String =
        "Τα τοπικά δεδομένα διαγράφηκαν, αλλά δεν ολοκληρώθηκε ή δεν επαληθεύτηκε η διαγραφή των εξωτερικών αυτόματων backup: $reason. Μπορείτε να ξαναδοκιμάσετε πριν την ανάκληση της άδειας φακέλου ή να συνεχίσετε και να τα διαγράψετε χειροκίνητα."

    private suspend fun deleteExternalAutoBackupsWithVerification(treeUri: String): Result<Unit> =
        runCatchingExceptCancellation {
            safBackupStorage.deleteAutoBackupFiles(treeUri)
        }.fold(
            onSuccess = { inner ->
                inner.exceptionOrNull()?.rethrowIfCancellation()
                inner.map { }
            },
            onFailure = { Result.failure(it) },
        )

    private fun handleSyncRunResult(result: SyncRunResult, showSkippedStatus: Boolean) {
        when (result) {
            is SyncRunResult.Success -> {
                refreshSummary()
                val extra = if (result.createdPreSyncBackup) " (λήφθηκε τοπικό backup .zip)" else ""
                _uiState.update {
                    it.copy(
                        statusMessage = "Ο συγχρονισμός ολοκληρώθηκε$extra.",
                        errorMessage = null,
                    )
                }
            }
            is SyncRunResult.ProfileConflict -> Unit
            is SyncRunResult.PermissionRevoked -> _uiState.update { it.copy(errorMessage = result.message) }
            is SyncRunResult.Error -> _uiState.update { it.copy(errorMessage = result.message) }
            is SyncRunResult.Skipped -> if (showSkippedStatus) {
                _uiState.update { it.copy(statusMessage = result.reason) }
            }
        }
    }

    fun refreshSummary() {
        viewModelScope.launch {
            val (days, slots) = spreadsheetHistoryUseCase.getCurrentDatabaseSummary()
            _uiState.update { it.copy(currentDaysCount = days, currentSlotsCount = slots) }
        }
    }

    fun onExport(
        format: SpreadsheetFileFormat,
        onReadyToShare: (ExportedArchiveFile) -> Unit,
    ) {
        exportSheets(format) { bytes ->
            archiveBackupManager.writeExportFile(bytes = bytes, format = format).map { exported ->
                exported.displayName to { onReadyToShare(exported) }
            }
        }
    }

    internal fun exportSheets(
        format: SpreadsheetFileFormat,
        writeExport: suspend (ByteArray) -> Result<Pair<String, () -> Unit>>,
    ) {
        if (!tryStartWork()) return

        viewModelScope.launch {
            try {
                val bytes = runCatchingExceptCancellation {
                    when (format) {
                        SpreadsheetFileFormat.XLSX -> spreadsheetHistoryUseCase.exportXlsx()
                        SpreadsheetFileFormat.CSV -> spreadsheetHistoryUseCase.exportCsv()
                    }
                }.getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            errorMessage = "Αποτυχία εξαγωγής δεδομένων: ${err.message ?: "άγνωστο σφάλμα"}.",
                        )
                    }
                    return@launch
                }

                writeExport(bytes).fold(
                    onSuccess = { (displayName, onReady) ->
                        // Do NOT update lastBackupEpochMs for partial XLSX/CSV exports.
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                statusMessage = "Δημιουργήθηκε το αρχείο $displayName.",
                                errorMessage = null,
                            )
                        }
                        onReady()
                    },
                    onFailure = { err ->
                        err.rethrowIfCancellation()
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                errorMessage = "Αδυναμία αποθήκευσης αρχείου εξαγωγής: ${err.message ?: "άγνωστο σφάλμα"}.",
                            )
                        }
                    },
                )
            } finally {
                releaseWorkingIfActive()
            }
        }
    }

    /**
     * Creates a full plaintext `.zip` backup and writes it directly to the user-selected SAF
     * document [uri]. Updates `lastBackupEpochMs` ONLY after confirmed, verified persistence.
     */
    fun onSaveFullBackupZipToUri(uri: Uri) {
        saveFullBackupZip { bytes ->
            archiveBackupManager.writeZipToUri(uri = uri, bytes = bytes)
        }
    }

    internal fun saveFullBackupZip(writeZip: suspend (ByteArray) -> Result<String>) {
        if (!tryStartWork()) return

        viewModelScope.launch {
            try {
                backupMutex.withLock {
                    val snapshot = runCatchingExceptCancellation {
                        backupZipUseCase.createBackupZipSnapshot(snapshotEpochMs = nowEpochMsProvider())
                    }.getOrElse { err ->
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                errorMessage = formatZipError(err, "Αποτυχία δημιουργίας πακέτου .zip"),
                            )
                        }
                        return@withLock
                    }

                    writeZip(snapshot.bytes).fold(
                        onSuccess = { savedName ->
                            val latestDataChange = backupSettingsStore.getSettings().lastDataChangeEpochMs
                            val recordedEpochMs = resolveRecordedBackupEpochMs(
                                snapshotEpochMs = snapshot.snapshotEpochMs,
                                capturedDataChangeEpochMs = snapshot.capturedDataChangeEpochMs,
                                latestDataChangeEpochMs = latestDataChange,
                            )
                            backupSettingsStore.recordBackupSuccess(epochMs = recordedEpochMs)
                            val updatedSettings = runCatchingExceptCancellation {
                                backupSettingsStore.getSettings()
                            }.getOrNull()
                            if (updatedSettings != null &&
                                updatedSettings.autoBackupEnabled &&
                                !updatedSettings.autoBackupTreeUri.isNullOrBlank()
                            ) {
                                runCatchingExceptCancellation {
                                    backupScheduler.syncSchedule(updatedSettings)
                                }
                            }
                            _uiState.update {
                                it.copy(
                                    isWorking = false,
                                    statusMessage = "Αποθηκεύτηκε το πλήρες αντίγραφο $savedName.",
                                    errorMessage = null,
                                )
                            }
                        },
                        onFailure = { err ->
                            err.rethrowIfCancellation()
                            _uiState.update {
                                it.copy(
                                    isWorking = false,
                                    errorMessage = formatZipError(err, "Αδυναμία αποθήκευσης .zip"),
                                )
                            }
                        },
                    )
                }
            } finally {
                releaseWorkingIfActive()
            }
        }
    }

    /** Explicitly leaves `lastBackupEpochMs` untouched when the user cancels the save dialog. */
    fun onFullBackupZipSaveCancelled() {
        // No-op: backup timestamp only advances after a confirmed full ZIP write.
    }

    /**
     * Generates a temporary `.zip` for sharing without advancing `lastBackupEpochMs`, because
     * Android share sheets cannot confirm whether the user actually saved the file.
     */
    internal fun exportFullBackupZipForShare(
        writeZip: suspend (ByteArray, String) -> Result<Pair<String, () -> Unit>>,
    ) {
        if (!tryStartWork()) return

        viewModelScope.launch {
            try {
                backupMutex.withLock {
                    val snapshot = runCatchingExceptCancellation {
                        backupZipUseCase.createBackupZipSnapshot(snapshotEpochMs = nowEpochMsProvider())
                    }.getOrElse { err ->
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                errorMessage = formatZipError(err, "Αποτυχία δημιουργίας πακέτου .zip"),
                            )
                        }
                        return@withLock
                    }

                    val fileName = formatBackupZipFileName(snapshot.snapshotEpochMs)
                    writeZip(snapshot.bytes, fileName).fold(
                        onSuccess = { (displayName, onReady) ->
                            _uiState.update {
                                it.copy(
                                    isWorking = false,
                                    statusMessage = "Δημιουργήθηκε το πλήρες αντίγραφο $displayName.",
                                    errorMessage = null,
                                )
                            }
                            onReady()
                        },
                        onFailure = { err ->
                            err.rethrowIfCancellation()
                            _uiState.update {
                                it.copy(
                                    isWorking = false,
                                    errorMessage = formatZipError(err, "Αδυναμία αποθήκευσης .zip"),
                                )
                            }
                        },
                    )
                }
            } finally {
                releaseWorkingIfActive()
            }
        }
    }

    fun onImportFileSelected(uri: Uri) {
        importFromSource { archiveBackupManager.readImportBytes(uri) }
    }

    internal fun importFromSource(readImport: suspend () -> Result<Pair<String, ByteArray>>) {
        if (!tryStartWork()) return

        viewModelScope.launch {
            try {
                readImport().fold(
                    onSuccess = { (fileName, bytes) ->
                        if (backupZipUseCase.isBackupZip(bytes)) {
                            when (val zipResult = backupZipUseCase.parseBackupZip(bytes)) {
                                is BackupZipParseResult.Success -> {
                                    val parsedZip = zipResult.data
                                    _uiState.update {
                                        it.copy(
                                            isWorking = false,
                                            pendingImport = parsedZip.sheetsImport,
                                            pendingBackupZip = parsedZip,
                                            restoreProfileAndSettings = parsedZip.metadata != null,
                                            pendingFileName = fileName,
                                            errorMessage = null,
                                        )
                                    }
                                }
                                is BackupZipParseResult.Error -> clearPendingImportWithError(zipResult.message)
                            }
                        } else {
                            when (val parsed = spreadsheetHistoryUseCase.parseImport(bytes)) {
                                is SpreadsheetParseResult.Success -> {
                                    _uiState.update {
                                        it.copy(
                                            isWorking = false,
                                            pendingImport = parsed.data,
                                            pendingBackupZip = null,
                                            restoreProfileAndSettings = false,
                                            pendingFileName = fileName,
                                            errorMessage = null,
                                        )
                                    }
                                }
                                is SpreadsheetParseResult.Error -> clearPendingImportWithError(parsed.message)
                            }
                        }
                    },
                    onFailure = { err ->
                        err.rethrowIfCancellation()
                        clearPendingImportWithError(
                            err.message ?: "Αδυναμία ανάγνωσης του επιλεγμένου αρχείου.",
                        )
                    },
                )
            } finally {
                releaseWorkingIfActive()
            }
        }
    }

    fun onSelectStrategy(strategy: ImportStrategy) {
        _uiState.update { it.copy(selectedStrategy = strategy) }
    }

    fun onToggleRestoreProfileAndSettings(enabled: Boolean) {
        _uiState.update { it.copy(restoreProfileAndSettings = enabled) }
    }

    fun onConfirmImport(onProfilePhotoRestored: () -> Unit = {}) {
        val currentSnapshot = _uiState.value
        val pending = currentSnapshot.pendingImport ?: return
        if (!tryStartWork()) return

        viewModelScope.launch {
            try {
                backupMutex.withLock {
                    runCatchingExceptCancellation {
                        val pendingZip = currentSnapshot.pendingBackupZip
                        val photoChanged = if (pendingZip != null) {
                            backupZipUseCase.restoreFromBackupZip(
                                parsed = pendingZip,
                                strategy = currentSnapshot.selectedStrategy,
                                restoreProfileAndSettings = currentSnapshot.restoreProfileAndSettings,
                                onAfterSettingsCommitted = { updatedSettings ->
                                    backupScheduler.syncSchedule(updatedSettings)
                                },
                            )
                        } else {
                            spreadsheetHistoryUseCase.applyImport(pending.records, currentSnapshot.selectedStrategy)
                            false
                        }
                        val summary = spreadsheetHistoryUseCase.getCurrentDatabaseSummary()
                        Triple(summary.first, summary.second, photoChanged)
                    }.fold(
                        onSuccess = { (daysCount, slotsCount, photoChanged) ->
                            if (photoChanged) {
                                onProfilePhotoRestored()
                            }
                            val strategyDesc = when (currentSnapshot.selectedStrategy) {
                                ImportStrategy.MERGE_UPSERT -> "συγχώνευση"
                                ImportStrategy.REPLACE_ALL -> "πλήρης αντικατάσταση"
                            }
                            val restoredExtra = if (
                                currentSnapshot.pendingBackupZip?.metadata != null &&
                                currentSnapshot.restoreProfileAndSettings
                            ) {
                                " & επαναφορά προφίλ/ρυθμίσεων"
                            } else {
                                ""
                            }
                            _uiState.update {
                                it.copy(
                                    isWorking = false,
                                    currentDaysCount = daysCount,
                                    currentSlotsCount = slotsCount,
                                    pendingImport = null,
                                    pendingBackupZip = null,
                                    restoreProfileAndSettings = false,
                                    pendingFileName = null,
                                    statusMessage = "Ολοκληρώθηκε επιτυχώς ($strategyDesc$restoredExtra): ${pending.records.size} ημέρες, ${pending.totalSlotsCount} διαστήματα ταΐσματος.",
                                    errorMessage = null,
                                )
                            }
                        },
                        onFailure = { err ->
                            val refreshedSummary = runCatchingExceptCancellation {
                                spreadsheetHistoryUseCase.getCurrentDatabaseSummary()
                            }.getOrNull()
                            _uiState.update {
                                it.copy(
                                    isWorking = false,
                                    currentDaysCount = refreshedSummary?.first ?: it.currentDaysCount,
                                    currentSlotsCount = refreshedSummary?.second ?: it.currentSlotsCount,
                                    errorMessage = "Αποτυχία ενημέρωσης βάσης: ${err.message ?: "άγνωστο σφάλμα"}.",
                                )
                            }
                        },
                    )
                }
            } finally {
                releaseWorkingIfActive()
            }
        }
    }

    fun onCancelPendingImport() {
        _uiState.update {
            it.copy(
                pendingImport = null,
                pendingBackupZip = null,
                restoreProfileAndSettings = false,
                pendingFileName = null,
                errorMessage = null,
            )
        }
    }

    fun onToggleReminder(enabled: Boolean) {
        viewModelScope.launch {
            backupSettingsStore.setReminderEnabled(enabled, nowEpochMsProvider())
        }
    }

    fun onSelectReminderInterval(days: Int) {
        viewModelScope.launch {
            backupSettingsStore.setReminderIntervalDays(days, nowEpochMsProvider())
        }
    }

    fun onSnoozeReminder() {
        viewModelScope.launch {
            backupSettingsStore.snoozeReminderUntil(nowEpochMsProvider() + DEFAULT_SNOOZE_MILLIS)
        }
    }

    fun onToggleAutoBackup(enabled: Boolean) {
        viewModelScope.launch {
            backupSettingsStore.setAutoBackupEnabled(enabled, nowEpochMsProvider())
            val updated = backupSettingsStore.getSettings()
            backupScheduler.syncSchedule(updated)
        }
    }

    fun onSelectAutoBackupInterval(days: Int) {
        viewModelScope.launch {
            backupSettingsStore.setAutoBackupIntervalDays(days, nowEpochMsProvider())
            val updated = backupSettingsStore.getSettings()
            backupScheduler.syncSchedule(updated)
        }
    }

    fun onAutoBackupFolderSelected(treeUri: Uri, enableAutoBackupAfterPick: Boolean = false) {
        viewModelScope.launch {
            val previousUri = backupSettingsStore.getSettings().autoBackupTreeUri
            safBackupStorage.takePersistableTreePermission(treeUri).fold(
                onSuccess = { displayName ->
                    val newUriString = treeUri.toString()
                    backupSettingsStore.setAutoBackupFolder(newUriString, displayName)
                    if (!previousUri.isNullOrBlank() && previousUri != newUriString) {
                        safBackupStorage.releasePersistableTreePermission(previousUri)
                    }
                    if (enableAutoBackupAfterPick) {
                        backupSettingsStore.setAutoBackupEnabled(true, nowEpochMsProvider())
                    }
                    val updated = backupSettingsStore.getSettings()
                    backupScheduler.syncSchedule(updated)
                    _uiState.update {
                        it.copy(
                            statusMessage = "Επιλέχθηκε ο φάκελος backup: $displayName.",
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { err ->
                    err.rethrowIfCancellation()
                    val message = "Δεν ήταν δυνατή η αποθήκευση άδειας φακέλου SAF: ${err.message ?: "άγνωστο σφάλμα"}."
                    backupSettingsStore.setLastAutoBackupError(message)
                    _uiState.update {
                        it.copy(errorMessage = message)
                    }
                },
            )
        }
    }

    fun onRunAutoBackupNow() {
        if (!tryStartWork()) return
        viewModelScope.launch {
            try {
                when (val result = autoBackupExecutor.runBackup(force = true)) {
                    is AutoBackupRunResult.Success -> {
                        val updatedSettings = runCatchingExceptCancellation {
                            backupSettingsStore.getSettings()
                        }.getOrNull()
                        if (updatedSettings != null) {
                            runCatchingExceptCancellation {
                                backupScheduler.syncSchedule(updatedSettings)
                            }
                        }
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                statusMessage = "Αποθηκεύτηκε το αυτόματο backup: ${result.fileName}.",
                                errorMessage = result.rotationWarning,
                            )
                        }
                    }
                    is AutoBackupRunResult.Skipped -> {
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                statusMessage = result.reason,
                                errorMessage = null,
                            )
                        }
                    }
                    is AutoBackupRunResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                errorMessage = result.message,
                            )
                        }
                    }
                }
            } finally {
                releaseWorkingIfActive()
            }
        }
    }

    fun onDismissAutoBackupError() {
        viewModelScope.launch {
            backupSettingsStore.setLastAutoBackupError(null)
        }
    }

    /**
     * Permanently deletes all local database rows, profile photos, cached export/share files, and
     * backup/reminder settings; cancels scheduled auto-backup, releases persistable SAF URI
     * permissions, and optionally removes external `meraproti_autobackup_*.zip` archives.
     */
    fun onResetAllData(
        deleteExternalAutoBackups: Boolean = false,
        onResetCompleted: () -> Unit,
    ) {
        if (!tryStartWork(clearCleanupWarning = true)) return

        viewModelScope.launch {
            try {
                backupMutex.withLock {
                    val previousTreeUri = runCatchingExceptCancellation {
                        backupSettingsStore.getSettings().autoBackupTreeUri
                    }.getOrElse { err ->
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                errorMessage = "Αποτυχία διαγραφής δεδομένων: ${err.message ?: "άγνωστο σφάλμα"}.",
                            )
                        }
                        return@withLock
                    }

                    // 1. Perform core local reset FIRST; if it fails, never touch SAF permissions or external backups.
                    val coreResetResult = runCatchingExceptCancellation {
                        resetAllDataUseCase()
                        backupSettingsStore.onAllDataReset()
                        cloudSyncCoordinator?.resetLocalSyncState()
                    }
                    if (coreResetResult.isFailure) {
                        val err = coreResetResult.exceptionOrNull()
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                errorMessage = "Αποτυχία διαγραφής δεδομένων: ${err?.message ?: "άγνωστο σφάλμα"}.",
                            )
                        }
                        return@withLock
                    }

                    // 2. Core reset succeeded: cancel schedule and optionally delete & verify external backups.
                    //    Retain SAF treeUri permission on failure so the user can retry before releasing it.
                    runCatchingExceptCancellation { backupScheduler.cancelScheduledAutoBackup() }
                    if (deleteExternalAutoBackups && !previousTreeUri.isNullOrBlank()) {
                        val externalResult = deleteExternalAutoBackupsWithVerification(previousTreeUri)
                        if (externalResult.isFailure) {
                            val reason = externalResult.exceptionOrNull()?.message ?: "άγνωστο σφάλμα"
                            val warning = buildExternalCleanupWarning(reason)
                            _uiState.update {
                                it.copy(
                                    isWorking = false,
                                    currentDaysCount = 0,
                                    currentSlotsCount = 0,
                                    pendingImport = null,
                                    pendingBackupZip = null,
                                    restoreProfileAndSettings = false,
                                    pendingFileName = null,
                                    statusMessage = null,
                                    errorMessage = warning,
                                    externalBackupCleanupWarning = warning,
                                    pendingExternalBackupCleanupTreeUri = previousTreeUri,
                                )
                            }
                            return@withLock
                        }
                    }
                    safBackupStorage.releasePersistableTreePermission(previousTreeUri)

                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            currentDaysCount = 0,
                            currentSlotsCount = 0,
                            pendingImport = null,
                            pendingBackupZip = null,
                            restoreProfileAndSettings = false,
                            pendingFileName = null,
                            statusMessage = null,
                            errorMessage = null,
                            externalBackupCleanupWarning = null,
                            pendingExternalBackupCleanupTreeUri = null,
                        )
                    }
                    onResetCompleted()
                }
            } finally {
                releaseWorkingIfActive()
            }
        }
    }

    /**
     * Retries deleting external `meraproti_autobackup_*.zip` / `.tmp` files using the retained
     * SAF `treeUri` permission after a partial reset cleanup failure.
     */
    fun onRetryExternalBackupCleanup(onResetCompleted: () -> Unit) {
        val treeUri = _uiState.value.pendingExternalBackupCleanupTreeUri ?: return
        if (!tryStartWork()) return

        viewModelScope.launch {
            try {
                backupMutex.withLock {
                    val externalResult = deleteExternalAutoBackupsWithVerification(treeUri)
                    if (externalResult.isFailure) {
                        val reason = externalResult.exceptionOrNull()?.message ?: "άγνωστο σφάλμα"
                        val warning = buildExternalCleanupWarning(reason)
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                errorMessage = warning,
                                externalBackupCleanupWarning = warning,
                                pendingExternalBackupCleanupTreeUri = treeUri,
                            )
                        }
                        return@withLock
                    }

                    safBackupStorage.releasePersistableTreePermission(treeUri)
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            errorMessage = null,
                            externalBackupCleanupWarning = null,
                            pendingExternalBackupCleanupTreeUri = null,
                        )
                    }
                    onResetCompleted()
                }
            } finally {
                releaseWorkingIfActive()
            }
        }
    }

    fun onAcknowledgeExternalBackupCleanupWarning(onContinue: () -> Unit) {
        val pendingTreeUri = _uiState.value.pendingExternalBackupCleanupTreeUri
        if (!pendingTreeUri.isNullOrBlank()) {
            safBackupStorage.releasePersistableTreePermission(pendingTreeUri)
        }
        _uiState.update {
            it.copy(
                errorMessage = null,
                externalBackupCleanupWarning = null,
                pendingExternalBackupCleanupTreeUri = null,
            )
        }
        onContinue()
    }

    override fun onCleared() {
        val pendingTreeUri = _uiState.value.pendingExternalBackupCleanupTreeUri
        if (!pendingTreeUri.isNullOrBlank()) {
            safBackupStorage.releasePersistableTreePermission(pendingTreeUri)
        }
        super.onCleared()
    }

    fun onDismissMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun onDriveSyncFileSelected(uri: Uri) {
        val storage = safSyncFileStorage ?: return
        val store = syncSettingsStore ?: return
        val coordinator = cloudSyncCoordinator ?: return
        viewModelScope.launch {
            val previousUri = runCatchingExceptCancellation { store.getSettings().syncFileUri }.getOrNull()
            storage.takePersistableDocumentPermission(uri).fold(
                onSuccess = { displayName ->
                    val newUriString = uri.toString()
                    store.setLinkedFile(newUriString, displayName, enableSync = true)
                    if (!previousUri.isNullOrBlank() && previousUri != newUriString) {
                        storage.releasePersistableDocumentPermission(previousUri)
                    }
                    handleSyncRunResult(coordinator.syncNow(), showSkippedStatus = false)
                },
                onFailure = { err ->
                    err.rethrowIfCancellation()
                    val msg = "Δεν ήταν δυνατή η αποθήκευση άδειας αρχείου Google Drive: ${err.message ?: "άγνωστο σφάλμα"}."
                    store.recordSyncFailure(nowEpochMsProvider(), msg, permissionRevoked = true)
                    _uiState.update { it.copy(errorMessage = msg) }
                },
            )
        }
    }

    fun onToggleDriveSync(enabled: Boolean) {
        val coordinator = cloudSyncCoordinator ?: return
        val store = syncSettingsStore ?: return
        viewModelScope.launch {
            if (!enabled) {
                coordinator.disableSync()
                _uiState.update {
                    it.copy(statusMessage = "Ο συγχρονισμός απενεργοποιήθηκε. Το αρχείο στο Drive παρέμεινε ως έχει.")
                }
            } else {
                store.setSyncEnabled(true)
                onRunDriveSyncNow()
            }
        }
    }

    fun onRunDriveSyncNow(profileResolution: ProfileConflictResolution? = null) {
        val coordinator = cloudSyncCoordinator ?: return
        viewModelScope.launch {
            handleSyncRunResult(coordinator.syncNow(profileResolution), showSkippedStatus = true)
        }
    }

    fun onDismissDriveSyncError() {
        val store = syncSettingsStore ?: return
        viewModelScope.launch { store.clearSyncError() }
    }

    fun onDismissProfileConflict() {
        cloudSyncCoordinator?.dismissProfileConflict()
    }

    companion object {
        fun factory(
            spreadsheetHistoryUseCase: SpreadsheetHistoryUseCase,
            archiveBackupManager: ArchiveBackupGateway,
            resetAllDataUseCase: ResetAllDataUseCase,
            backupSettingsStore: BackupSettingsStore,
            backupZipUseCase: BackupZipUseCase,
            safBackupStorage: SafBackupGateway,
            autoBackupExecutor: AutoBackupExecutor,
            backupScheduler: BackupScheduler,
            backupMutex: Mutex = Mutex(),
            cloudSyncCoordinator: CloudSyncCoordinator? = null,
            syncSettingsStore: SyncSettingsStore? = null,
            safSyncFileStorage: SafSyncFileStorage? = null,
        ): ViewModelProvider.Factory = singleViewModelFactory {
            DataManagementViewModel(
                spreadsheetHistoryUseCase = spreadsheetHistoryUseCase,
                archiveBackupManager = archiveBackupManager,
                resetAllDataUseCase = resetAllDataUseCase,
                backupSettingsStore = backupSettingsStore,
                backupZipUseCase = backupZipUseCase,
                safBackupStorage = safBackupStorage,
                autoBackupExecutor = autoBackupExecutor,
                backupScheduler = backupScheduler,
                backupMutex = backupMutex,
                cloudSyncCoordinator = cloudSyncCoordinator,
                syncSettingsStore = syncSettingsStore,
                safSyncFileStorage = safSyncFileStorage,
            )
        }
    }
}
