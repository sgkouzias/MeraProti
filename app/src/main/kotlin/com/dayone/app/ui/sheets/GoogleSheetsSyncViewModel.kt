package com.dayone.app.ui.sheets

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dayone.app.data.backup.AutoBackupExecutor
import com.dayone.app.data.local.ExportedSheetsFile
import com.dayone.app.data.sync.SafSyncFileStorage
import com.dayone.app.domain.backup.AutoBackupRunResult
import com.dayone.app.domain.backup.BackupReminderPolicy
import com.dayone.app.domain.backup.BackupScheduler
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.BackupSettingsStore
import com.dayone.app.domain.backup.BackupZipParseResult
import com.dayone.app.domain.backup.BackupZipTooLargeException
import com.dayone.app.domain.backup.DEFAULT_SNOOZE_MILLIS
import com.dayone.app.domain.backup.ParsedBackupZip
import com.dayone.app.domain.backup.SafBackupGateway
import com.dayone.app.domain.backup.SheetsExportGateway
import com.dayone.app.domain.backup.formatBackupZipFileName
import com.dayone.app.domain.backup.resolveRecordedBackupEpochMs
import com.dayone.app.domain.backup.rethrowIfCancellation
import com.dayone.app.domain.backup.runCatchingExceptCancellation
import com.dayone.app.domain.sheets.ImportStrategy
import com.dayone.app.domain.sheets.ParsedSheetsImport
import com.dayone.app.domain.sheets.SheetsFileFormat
import com.dayone.app.domain.sheets.SheetsParseResult
import com.dayone.app.domain.sync.DriveSyncCoordinator
import com.dayone.app.domain.sync.DriveSyncSettings
import com.dayone.app.domain.sync.ProfileConflictPrompt
import com.dayone.app.domain.sync.ProfileConflictResolution
import com.dayone.app.domain.sync.SyncRunResult
import com.dayone.app.domain.sync.SyncSettingsStore
import com.dayone.app.domain.usecase.BackupZipUseCase
import com.dayone.app.domain.usecase.ResetAllDataUseCase
import com.dayone.app.domain.usecase.SyncGoogleSheetsUseCase
import com.dayone.app.ui.util.singleViewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Immutable UI state for [GoogleSheetsSyncScreen] tracking export/import progress, backups, and previews. */
data class GoogleSheetsSyncUiState(
    val currentDaysCount: Int = 0,
    val currentSlotsCount: Int = 0,
    val isWorking: Boolean = false,
    val pendingImport: ParsedSheetsImport? = null,
    val pendingBackupZip: ParsedBackupZip? = null,
    val restoreProfileAndSettings: Boolean = false,
    val pendingFileName: String? = null,
    val selectedStrategy: ImportStrategy = ImportStrategy.MERGE_UPSERT,
    val backupSettings: BackupSettings = BackupSettings(),
    val showBackupReminder: Boolean = false,
    val daysSinceLastBackup: Int? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val externalBackupCleanupWarning: String? = null,
    val pendingExternalBackupCleanupTreeUri: String? = null,
    val driveSyncSettings: DriveSyncSettings = DriveSyncSettings(),
    val isDriveSyncing: Boolean = false,
    val pendingProfileConflict: ProfileConflictPrompt? = null,
)

/**
 * Coordinates `.xlsx`/`.csv`/`.zip` export, file import parsing, merge/replace confirmation flows,
 * in-app backup reminders, SAF auto-backup scheduling, and opt-in Google Drive SAF record sync.
 */
class GoogleSheetsSyncViewModel(
    private val syncUseCase: SyncGoogleSheetsUseCase,
    private val fileManager: SheetsExportGateway,
    private val resetAllDataUseCase: ResetAllDataUseCase,
    private val backupSettingsStore: BackupSettingsStore,
    private val backupZipUseCase: BackupZipUseCase,
    private val safBackupStorage: SafBackupGateway,
    private val autoBackupExecutor: AutoBackupExecutor,
    private val backupScheduler: BackupScheduler,
    private val backupMutex: Mutex = Mutex(),
    private val nowEpochMsProvider: () -> Long = { System.currentTimeMillis() },
    private val driveSyncCoordinator: DriveSyncCoordinator? = null,
    private val syncSettingsStore: SyncSettingsStore? = null,
    private val safSyncFileStorage: SafSyncFileStorage? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GoogleSheetsSyncUiState())
    val uiState: StateFlow<GoogleSheetsSyncUiState> = _uiState.asStateFlow()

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
        if (driveSyncCoordinator != null) {
            viewModelScope.launch {
                driveSyncCoordinator.state.collect { runtime ->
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

    private fun tryStartWork(): Boolean {
        while (true) {
            val current = _uiState.value
            if (current.isWorking) return false
            val next = current.copy(
                isWorking = true,
                statusMessage = null,
                errorMessage = null,
            )
            if (_uiState.compareAndSet(current, next)) return true
        }
    }

    fun refreshSummary() {
        viewModelScope.launch {
            val (days, slots) = syncUseCase.getCurrentDatabaseSummary()
            _uiState.update { it.copy(currentDaysCount = days, currentSlotsCount = slots) }
        }
    }

    fun onExport(
        format: SheetsFileFormat,
        onReadyToShare: (ExportedSheetsFile) -> Unit,
    ) {
        exportSheets(format) { bytes ->
            fileManager.writeExportFile(bytes = bytes, format = format).map { exported ->
                exported.displayName to { onReadyToShare(exported) }
            }
        }
    }

    internal fun exportSheets(
        format: SheetsFileFormat,
        writeExport: suspend (ByteArray) -> Result<Pair<String, () -> Unit>>,
    ) {
        if (_uiState.value.isWorking) return

        _uiState.update {
            it.copy(isWorking = true, statusMessage = null, errorMessage = null)
        }
        viewModelScope.launch {
            val bytesResult = runCatchingExceptCancellation {
                when (format) {
                    SheetsFileFormat.XLSX -> syncUseCase.exportXlsx()
                    SheetsFileFormat.CSV -> syncUseCase.exportCsv()
                }
            }
            val bytes = bytesResult.getOrElse { err ->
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
        }
    }

    /**
     * Creates a full plaintext `.zip` backup and writes it directly to the user-selected SAF
     * document [uri]. Updates `lastBackupEpochMs` ONLY after confirmed, verified persistence.
     */
    fun onSaveFullBackupZipToUri(uri: Uri) {
        saveFullBackupZip { bytes ->
            fileManager.writeZipToUri(uri = uri, bytes = bytes)
        }
    }

    internal fun saveFullBackupZip(writeZip: suspend (ByteArray) -> Result<String>) {
        if (_uiState.value.isWorking) return

        _uiState.update {
            it.copy(isWorking = true, statusMessage = null, errorMessage = null)
        }
        viewModelScope.launch {
            backupMutex.withLock {
                val snapshot = runCatchingExceptCancellation {
                    backupZipUseCase.createBackupZipSnapshot(snapshotEpochMs = nowEpochMsProvider())
                }.getOrElse { err ->
                    val message = if (err is BackupZipTooLargeException) {
                        err.message ?: "Το πλήρες αντίγραφο (.zip) υπερβαίνει το μέγιστο επιτρεπτό όριο μεγέθους."
                    } else {
                        "Αποτυχία δημιουργίας πακέτου .zip: ${err.message ?: "άγνωστο σφάλμα"}."
                    }
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            errorMessage = message,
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
                        val message = if (err is BackupZipTooLargeException) {
                            err.message ?: "Το πλήρες αντίγραφο (.zip) υπερβαίνει το μέγιστο επιτρεπτό όριο μεγέθους."
                        } else {
                            "Αδυναμία αποθήκευσης .zip: ${err.message ?: "άγνωστο σφάλμα"}."
                        }
                        _uiState.update {
                            it.copy(
                                isWorking = false,
                                errorMessage = message,
                            )
                        }
                    },
                )
            }
        }
    }

    /** Explicitly leaves `lastBackupEpochMs` untouched when the user cancels the save dialog. */
    fun onFullBackupZipSaveCancelled() {
        // No-op: backup timestamp only advances after a confirmed full ZIP write.
    }

    /**
     * Generates a temporary `.zip` for the share sheet without advancing `lastBackupEpochMs`,
     * because Android share sheets cannot confirm whether the user actually saved the file.
     */
    fun onExportFullBackupZip(onReadyToShare: (ExportedSheetsFile) -> Unit) {
        exportFullBackupZipForShare { bytes, fileName ->
            fileManager.writeBackupZipFile(bytes = bytes, fileName = fileName).map { exported ->
                exported.displayName to { onReadyToShare(exported) }
            }
        }
    }

    internal fun exportFullBackupZipForShare(
        writeZip: suspend (ByteArray, String) -> Result<Pair<String, () -> Unit>>,
    ) {
        if (_uiState.value.isWorking) return

        _uiState.update {
            it.copy(isWorking = true, statusMessage = null, errorMessage = null)
        }
        viewModelScope.launch {
            backupMutex.withLock {
                val now = nowEpochMsProvider()
                val snapshot = runCatchingExceptCancellation {
                    backupZipUseCase.createBackupZipSnapshot(snapshotEpochMs = now)
                }.getOrElse { err ->
                    val message = if (err is BackupZipTooLargeException) {
                        err.message ?: "Το πλήρες αντίγραφο (.zip) υπερβαίνει το μέγιστο επιτρεπτό όριο μεγέθους."
                    } else {
                        "Αποτυχία δημιουργίας πακέτου .zip: ${err.message ?: "άγνωστο σφάλμα"}."
                    }
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            errorMessage = message,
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
                                errorMessage = "Αδυναμία αποθήκευσης .zip: ${err.message ?: "άγνωστο σφάλμα"}.",
                            )
                        }
                    },
                )
            }
        }
    }

    fun onImportFileSelected(uri: Uri) {
        importFromSource { fileManager.readImportBytes(uri) }
    }

    internal fun importFromSource(readImport: suspend () -> Result<Pair<String, ByteArray>>) {
        if (_uiState.value.isWorking) return

        _uiState.update {
            it.copy(isWorking = true, statusMessage = null, errorMessage = null)
        }
        viewModelScope.launch {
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
                            is BackupZipParseResult.Error -> {
                                _uiState.update {
                                    it.copy(
                                        isWorking = false,
                                        pendingImport = null,
                                        pendingBackupZip = null,
                                        restoreProfileAndSettings = false,
                                        pendingFileName = null,
                                        errorMessage = zipResult.message,
                                    )
                                }
                            }
                        }
                    } else {
                        when (val parsed = syncUseCase.parseImport(bytes)) {
                            is SheetsParseResult.Success -> {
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
                            is SheetsParseResult.Error -> {
                                _uiState.update {
                                    it.copy(
                                        isWorking = false,
                                        pendingImport = null,
                                        pendingBackupZip = null,
                                        restoreProfileAndSettings = false,
                                        pendingFileName = null,
                                        errorMessage = parsed.message,
                                    )
                                }
                            }
                        }
                    }
                },
                onFailure = { err ->
                    err.rethrowIfCancellation()
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            pendingImport = null,
                            pendingBackupZip = null,
                            restoreProfileAndSettings = false,
                            pendingFileName = null,
                            errorMessage = err.message ?: "Αδυναμία ανάγνωσης του επιλεγμένου αρχείου.",
                        )
                    }
                },
            )
        }
    }

    fun onSelectStrategy(strategy: ImportStrategy) {
        _uiState.update { it.copy(selectedStrategy = strategy) }
    }

    fun onToggleRestoreProfileAndSettings(enabled: Boolean) {
        _uiState.update { it.copy(restoreProfileAndSettings = enabled) }
    }

    fun onConfirmImport(onProfilePhotoRestored: () -> Unit = {}) {
        val current = _uiState.value
        val pending = current.pendingImport ?: return
        if (current.isWorking) return

        _uiState.update { it.copy(isWorking = true, statusMessage = null, errorMessage = null) }
        viewModelScope.launch {
            backupMutex.withLock {
                runCatchingExceptCancellation {
                    val pendingZip = current.pendingBackupZip
                    val photoChanged = if (pendingZip != null) {
                        backupZipUseCase.restoreFromBackupZip(
                            parsed = pendingZip,
                            strategy = current.selectedStrategy,
                            restoreProfileAndSettings = current.restoreProfileAndSettings,
                            onAfterSettingsCommitted = { updatedSettings ->
                                backupScheduler.syncSchedule(updatedSettings)
                            },
                        )
                    } else {
                        syncUseCase.applyImport(pending.records, current.selectedStrategy)
                        false
                    }
                    val summary = syncUseCase.getCurrentDatabaseSummary()
                    Triple(summary.first, summary.second, photoChanged)
                }.fold(
                    onSuccess = { (daysCount, slotsCount, photoChanged) ->
                        if (photoChanged) {
                            onProfilePhotoRestored()
                        }
                        val strategyDesc = when (current.selectedStrategy) {
                            ImportStrategy.MERGE_UPSERT -> "συγχώνευση"
                            ImportStrategy.REPLACE_ALL -> "πλήρης αντικατάσταση"
                        }
                        val restoredExtra = if (
                            current.pendingBackupZip?.metadata != null &&
                            current.restoreProfileAndSettings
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
                            syncUseCase.getCurrentDatabaseSummary()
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
                _uiState.update { if (it.isWorking) it.copy(isWorking = false) else it }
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
        if (_uiState.value.isWorking) return

        _uiState.update {
            it.copy(
                isWorking = true,
                statusMessage = null,
                errorMessage = null,
                externalBackupCleanupWarning = null,
                pendingExternalBackupCleanupTreeUri = null,
            )
        }
        viewModelScope.launch {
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
                    driveSyncCoordinator?.resetLocalSyncState()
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
                    val externalResult = runCatchingExceptCancellation {
                        safBackupStorage.deleteAutoBackupFiles(previousTreeUri)
                    }.fold(
                        onSuccess = { inner ->
                            inner.exceptionOrNull()?.rethrowIfCancellation()
                            inner
                        },
                        onFailure = { Result.failure(it) },
                    )
                    if (externalResult.isFailure) {
                        val reason = externalResult.exceptionOrNull()?.message ?: "άγνωστο σφάλμα"
                        val warning = "Τα τοπικά δεδομένα διαγράφηκαν, αλλά δεν ολοκληρώθηκε ή δεν επαληθεύτηκε η διαγραφή των εξωτερικών αυτόματων backup: $reason. Μπορείτε να ξαναδοκιμάσετε πριν την ανάκληση της άδειας φακέλου ή να συνεχίσετε και να τα διαγράψετε χειροκίνητα."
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
                    safBackupStorage.releasePersistableTreePermission(previousTreeUri)
                } else {
                    safBackupStorage.releasePersistableTreePermission(previousTreeUri)
                }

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
        }
    }

    /**
     * Retries deleting external `meraproti_autobackup_*.zip` / `.tmp` files using the retained
     * SAF `treeUri` permission after a partial reset cleanup failure.
     */
    fun onRetryExternalBackupCleanup(onResetCompleted: () -> Unit) {
        val current = _uiState.value
        val treeUri = current.pendingExternalBackupCleanupTreeUri ?: return
        if (current.isWorking) return

        _uiState.update {
            it.copy(isWorking = true, statusMessage = null, errorMessage = null)
        }
        viewModelScope.launch {
            backupMutex.withLock {
                val externalResult = runCatchingExceptCancellation {
                    safBackupStorage.deleteAutoBackupFiles(treeUri)
                }.fold(
                    onSuccess = { inner ->
                        inner.exceptionOrNull()?.rethrowIfCancellation()
                        inner
                    },
                    onFailure = { Result.failure(it) },
                )
                if (externalResult.isFailure) {
                    val reason = externalResult.exceptionOrNull()?.message ?: "άγνωστο σφάλμα"
                    val warning = "Τα τοπικά δεδομένα διαγράφηκαν, αλλά δεν ολοκληρώθηκε ή δεν επαληθεύτηκε η διαγραφή των εξωτερικών αυτόματων backup: $reason. Μπορείτε να ξαναδοκιμάσετε πριν την ανάκληση της άδειας φακέλου ή να συνεχίσετε και να τα διαγράψετε χειροκίνητα."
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
        val coordinator = driveSyncCoordinator ?: return
        viewModelScope.launch {
            val previousUri = runCatchingExceptCancellation { store.getSettings().syncFileUri }.getOrNull()
            storage.takePersistableDocumentPermission(uri).fold(
                onSuccess = { displayName ->
                    val newUriString = uri.toString()
                    store.setLinkedFile(newUriString, displayName, enableSync = true)
                    if (!previousUri.isNullOrBlank() && previousUri != newUriString) {
                        storage.releasePersistableDocumentPermission(previousUri)
                    }
                    when (val result = coordinator.syncNow()) {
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
                        is SyncRunResult.Skipped -> Unit
                    }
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
        val coordinator = driveSyncCoordinator ?: return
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
        val coordinator = driveSyncCoordinator ?: return
        viewModelScope.launch {
            when (val result = coordinator.syncNow(profileResolution)) {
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
                is SyncRunResult.Skipped -> _uiState.update { it.copy(statusMessage = result.reason) }
            }
        }
    }

    fun onDismissDriveSyncError() {
        val store = syncSettingsStore ?: return
        viewModelScope.launch { store.clearSyncError() }
    }

    fun onDismissProfileConflict() {
        driveSyncCoordinator?.dismissProfileConflict()
    }

    companion object {
        fun factory(
            syncUseCase: SyncGoogleSheetsUseCase,
            fileManager: SheetsExportGateway,
            resetAllDataUseCase: ResetAllDataUseCase,
            backupSettingsStore: BackupSettingsStore,
            backupZipUseCase: BackupZipUseCase,
            safBackupStorage: SafBackupGateway,
            autoBackupExecutor: AutoBackupExecutor,
            backupScheduler: BackupScheduler,
            backupMutex: Mutex = Mutex(),
            driveSyncCoordinator: DriveSyncCoordinator? = null,
            syncSettingsStore: SyncSettingsStore? = null,
            safSyncFileStorage: SafSyncFileStorage? = null,
        ): ViewModelProvider.Factory = singleViewModelFactory {
            GoogleSheetsSyncViewModel(
                syncUseCase = syncUseCase,
                fileManager = fileManager,
                resetAllDataUseCase = resetAllDataUseCase,
                backupSettingsStore = backupSettingsStore,
                backupZipUseCase = backupZipUseCase,
                safBackupStorage = safBackupStorage,
                autoBackupExecutor = autoBackupExecutor,
                backupScheduler = backupScheduler,
                backupMutex = backupMutex,
                driveSyncCoordinator = driveSyncCoordinator,
                syncSettingsStore = syncSettingsStore,
                safSyncFileStorage = safSyncFileStorage,
            )
        }
    }
}
