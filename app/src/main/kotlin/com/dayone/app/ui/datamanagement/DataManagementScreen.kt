package com.dayone.app.ui.datamanagement

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.data.local.ExportedArchiveFile
import com.dayone.app.domain.backup.formatBackupZipFileName
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import com.dayone.app.domain.sync.ProfileConflictResolution
import com.dayone.app.domain.sync.SYNC_FILE_DEFAULT_NAME
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.BackupReminderBanner
import com.dayone.app.ui.components.DayOneFeedbackBanner
import com.dayone.app.ui.components.RetainedAnimatedVisibility
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.dayOneScaffoldWindowInsets
import com.dayone.app.ui.theme.dayOneTopAppBarWindowInsets
import com.dayone.app.ui.theme.performConfirm

private const val SYNC_LOG_TAG = "DataManagementScreen"

/**
 * «Διαχείριση Δεδομένων» screen for full `.zip` backup/auto-backup, offline `.xlsx`/`.csv`
 * export and import with preview/confirmation, opt-in cloud SAF record sync
 * (`meraproti-sync.json`, separate from `.zip` backups and excluding photos), and double-confirmed
 * full data reset.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataManagementScreen(
    uiState: DataManagementUiState,
    onBack: () -> Unit,
    onExport: (SpreadsheetFileFormat, (ExportedArchiveFile) -> Unit) -> Unit,
    onSaveFullBackupZipToUri: (Uri) -> Unit,
    onFullBackupZipSaveCancelled: () -> Unit = {},
    buildShareIntent: (ExportedArchiveFile) -> android.content.Intent,
    onImportFileSelected: (Uri) -> Unit,
    onSelectStrategy: (ImportStrategy) -> Unit,
    onToggleRestoreProfileAndSettings: (Boolean) -> Unit,
    onConfirmImport: () -> Unit,
    onCancelPendingImport: () -> Unit,
    onToggleReminder: (Boolean) -> Unit,
    onSelectReminderInterval: (Int) -> Unit,
    onSnoozeReminder: () -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onSelectAutoBackupInterval: (Int) -> Unit,
    onAutoBackupFolderSelected: (Uri, Boolean) -> Unit,
    onRunAutoBackupNow: () -> Unit,
    onDismissAutoBackupError: () -> Unit,
    onDismissMessages: () -> Unit,
    onResetAllData: (deleteExternalAutoBackups: Boolean) -> Unit,
    onRetryExternalBackupCleanup: () -> Unit = {},
    onAcknowledgeExternalBackupCleanupWarning: () -> Unit = {},
    onDriveSyncFileSelected: (Uri) -> Unit = {},
    onToggleDriveSync: (Boolean) -> Unit = {},
    onRunDriveSyncNow: (ProfileConflictResolution?) -> Unit = {},
    onDismissDriveSyncError: () -> Unit = {},
    onDismissProfileConflict: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    var showFirstResetDialog by rememberSaveable { mutableStateOf(false) }
    var showSecondResetDialog by rememberSaveable { mutableStateOf(false) }
    var resetAcknowledged by rememberSaveable { mutableStateOf(false) }
    var deleteExternalAutoBackups by rememberSaveable { mutableStateOf(false) }
    var pendingEnableAutoBackupAfterPick by rememberSaveable { mutableStateOf(false) }
    var showDriveSyncOptInDialog by rememberSaveable { mutableStateOf(false) }

    val createDriveSyncFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            onDriveSyncFileSelected(uri)
        }
    }

    val openDriveSyncFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onDriveSyncFileSelected(uri)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onImportFileSelected(uri)
        }
    }

    val createBackupZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            onSaveFullBackupZipToUri(uri)
        } else {
            onFullBackupZipSaveCancelled()
        }
    }

    val launchFullBackupZipSave = {
        createBackupZipLauncher.launch(formatBackupZipFileName(System.currentTimeMillis()))
    }

    val openTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        val enableAfter = pendingEnableAutoBackupAfterPick
        pendingEnableAutoBackupAfterPick = false
        if (uri != null) {
            onAutoBackupFolderSelected(uri, enableAfter)
        }
    }

    val launchShare: (ExportedArchiveFile) -> Unit = { exported ->
        runCatching {
            context.startActivity(buildShareIntent(exported))
        }.fold(
            onSuccess = {},
            onFailure = { error ->
                Log.w(SYNC_LOG_TAG, "Failed to launch export share intent", error)
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = dayOneScaffoldWindowInsets(),
        topBar = {
            TopAppBar(
                windowInsets = dayOneTopAppBarWindowInsets(),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Πίσω",
                        )
                    }
                },
                title = {
                    AutoSizeSingleLineText(
                        text = "Διαχείριση Δεδομένων",
                        style = MaterialTheme.typography.titleLarge,
                        minFontSize = 14.sp,
                        maxFontSize = 20.sp,
                    )
                },
            )
        },
    ) { innerPadding ->
        // No duplicate navigationBarsPadding(): innerPadding already accounts for safe bottom bar insets.
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding(),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                ),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 20.dp,
                end = 16.dp,
                bottom = innerPadding.calculateBottomPadding() + 48.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (uiState.isWorking) {
                item(key = "progress") {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (uiState.showBackupReminder) {
                item(key = "backup_reminder_banner") {
                    BackupReminderBanner(
                        daysSinceLastBackup = uiState.daysSinceLastBackup,
                        onExportNow = {
                            haptic.performConfirm()
                            launchFullBackupZipSave()
                        },
                        onSnooze = onSnoozeReminder,
                    )
                }
            }

            if (uiState.statusMessage != null) {
                item(key = "status_banner") {
                    DayOneFeedbackBanner(
                        text = uiState.statusMessage,
                        isError = false,
                        onDismiss = onDismissMessages,
                        dismissLabel = "OK",
                    )
                }
            }

            if (uiState.errorMessage != null) {
                item(key = "error_banner") {
                    DayOneFeedbackBanner(
                        text = uiState.errorMessage,
                        isError = true,
                        onDismiss = onDismissMessages,
                        dismissLabel = "OK",
                    )
                }
            }

            item(key = "export_section") {
                ExportDataSectionCard(
                    daysCount = uiState.currentDaysCount,
                    slotsCount = uiState.currentSlotsCount,
                    isWorking = uiState.isWorking,
                    onExportFormat = { format ->
                        haptic.performConfirm()
                        onExport(format, launchShare)
                    },
                    onSaveFullBackupZip = {
                        haptic.performConfirm()
                        launchFullBackupZipSave()
                    },
                )
            }

            item(key = "drive_sync_section") {
                CloudSyncCard(
                    settings = uiState.driveSyncSettings,
                    isWorking = uiState.isWorking,
                    isSyncing = uiState.isDriveSyncing,
                    onToggleSync = { enabled ->
                        if (enabled && uiState.driveSyncSettings.syncFileUri.isNullOrBlank()) {
                            showDriveSyncOptInDialog = true
                        } else {
                            onToggleDriveSync(enabled)
                        }
                    },
                    onCreateOrPickFile = {
                        showDriveSyncOptInDialog = true
                    },
                    onSyncNow = {
                        haptic.performConfirm()
                        onRunDriveSyncNow(null)
                    },
                    onDismissError = onDismissDriveSyncError,
                )
            }

            item(key = "backup_automation_section") {
                BackupAutomationCard(
                    settings = uiState.backupSettings,
                    isWorking = uiState.isWorking,
                    onToggleReminder = onToggleReminder,
                    onSelectReminderInterval = onSelectReminderInterval,
                    onToggleAutoBackup = { enabled ->
                        if (enabled && uiState.backupSettings.autoBackupTreeUri.isNullOrBlank()) {
                            pendingEnableAutoBackupAfterPick = true
                            openTreeLauncher.launch(null)
                        } else {
                            onToggleAutoBackup(enabled)
                        }
                    },
                    onSelectAutoBackupInterval = onSelectAutoBackupInterval,
                    onPickSafFolder = {
                        pendingEnableAutoBackupAfterPick = false
                        openTreeLauncher.launch(null)
                    },
                    onRunBackupNow = {
                        haptic.performConfirm()
                        onRunAutoBackupNow()
                    },
                    onDismissAutoBackupError = onDismissAutoBackupError,
                )
            }

            item(key = "import_section") {
                Column {
                    ImportHistorySectionCard(
                        isWorking = uiState.isWorking,
                        onPickImportFile = {
                            openDocumentLauncher.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/x-zip-compressed",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "text/csv",
                                    "text/comma-separated-values",
                                    "application/csv",
                                    "application/vnd.ms-excel",
                                    "*/*",
                                ),
                            )
                        },
                    )

                    RetainedAnimatedVisibility(
                        value = uiState.pendingImport,
                        enter = fadeIn(DayOneMotion.mediumTween()) + expandVertically(DayOneMotion.mediumTween()),
                        exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
                    ) { previewData ->
                        Column {
                            Spacer(modifier = Modifier.height(16.dp))
                            ImportPreviewCard(
                                fileName = uiState.pendingFileName ?: "Αρχείο",
                                parsed = previewData,
                                selectedStrategy = uiState.selectedStrategy,
                                isWorking = uiState.isWorking,
                                hasBackupMetadata = uiState.pendingBackupZip?.metadata != null,
                                hasBackupProfile = uiState.pendingBackupZip?.metadata?.profile != null,
                                hasBackupPhoto = uiState.pendingBackupZip?.babyPhotoBytes != null,
                                backupProfileName = uiState.pendingBackupZip?.metadata?.profile?.name,
                                restoreProfileAndSettings = uiState.restoreProfileAndSettings,
                                formatLabel = if (uiState.pendingBackupZip != null) "ZIP" else previewData.format.name,
                                onToggleRestoreProfileAndSettings = onToggleRestoreProfileAndSettings,
                                onSelectStrategy = onSelectStrategy,
                                onConfirm = onConfirmImport,
                                onCancel = onCancelPendingImport,
                            )
                        }
                    }
                }
            }

            item(key = "reset_section") {
                DestructiveResetSectionCard(
                    isWorking = uiState.isWorking,
                    onRequestReset = { showFirstResetDialog = true },
                )
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showFirstResetDialog) {
        ResetFirstConfirmationDialog(
            onContinue = {
                showFirstResetDialog = false
                resetAcknowledged = false
                deleteExternalAutoBackups = false
                showSecondResetDialog = true
            },
            onDismiss = { showFirstResetDialog = false },
        )
    }

    if (showSecondResetDialog) {
        val hasExternalAutoBackupFolder = !uiState.backupSettings.autoBackupTreeUri.isNullOrBlank()
        ResetSecondConfirmationDialog(
            hasExternalAutoBackupFolder = hasExternalAutoBackupFolder,
            deleteExternalAutoBackups = deleteExternalAutoBackups,
            resetAcknowledged = resetAcknowledged,
            isWorking = uiState.isWorking,
            onToggleDeleteExternal = { deleteExternalAutoBackups = it },
            onToggleAcknowledged = { resetAcknowledged = it },
            onConfirmReset = {
                haptic.performConfirm()
                val shouldDeleteExternal = hasExternalAutoBackupFolder && deleteExternalAutoBackups
                showSecondResetDialog = false
                resetAcknowledged = false
                deleteExternalAutoBackups = false
                onResetAllData(shouldDeleteExternal)
            },
            onDismiss = {
                showSecondResetDialog = false
                resetAcknowledged = false
                deleteExternalAutoBackups = false
            },
        )
    }

    val externalCleanupWarning = uiState.externalBackupCleanupWarning
    if (externalCleanupWarning != null) {
        ExternalBackupCleanupWarningDialog(
            warningMessage = externalCleanupWarning,
            canRetryCleanup = !uiState.pendingExternalBackupCleanupTreeUri.isNullOrBlank(),
            isWorking = uiState.isWorking,
            onRetryCleanup = onRetryExternalBackupCleanup,
            onAcknowledge = onAcknowledgeExternalBackupCleanupWarning,
        )
    }

    if (showDriveSyncOptInDialog) {
        CloudSyncOptInDialog(
            onCreateNewFile = {
                showDriveSyncOptInDialog = false
                createDriveSyncFileLauncher.launch(SYNC_FILE_DEFAULT_NAME)
            },
            onPickExistingFile = {
                showDriveSyncOptInDialog = false
                openDriveSyncFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onDismiss = { showDriveSyncOptInDialog = false },
        )
    }

    val pendingConflict = uiState.pendingProfileConflict
    if (pendingConflict != null) {
        ProfileConflictDialog(
            conflict = pendingConflict,
            onResolve = { resolution -> onRunDriveSyncNow(resolution) },
            onDismiss = onDismissProfileConflict,
        )
    }
}
