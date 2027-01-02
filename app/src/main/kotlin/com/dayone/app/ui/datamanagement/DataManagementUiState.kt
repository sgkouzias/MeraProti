package com.dayone.app.ui.datamanagement

import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.domain.backup.ParsedBackupZip
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.ParsedSpreadsheetImport
import com.dayone.app.domain.sync.DriveSyncSettings
import com.dayone.app.domain.sync.ProfileConflictPrompt

/**
 * Immutable UI state for [DataManagementScreen] tracking spreadsheet export/import progress,
 * full `.zip` backup reminders/automation, opt-in cloud record sync (`meraproti-sync.json`),
 * and destructive reset confirmation/cleanup warnings.
 */
data class DataManagementUiState(
    val currentDaysCount: Int = 0,
    val currentSlotsCount: Int = 0,
    val isWorking: Boolean = false,
    val pendingImport: ParsedSpreadsheetImport? = null,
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
