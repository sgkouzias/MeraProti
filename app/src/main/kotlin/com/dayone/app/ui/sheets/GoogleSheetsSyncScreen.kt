package com.dayone.app.ui.sheets

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.data.local.ExportedSheetsFile
import com.dayone.app.domain.backup.formatBackupZipFileName
import com.dayone.app.domain.sheets.ImportStrategy
import com.dayone.app.domain.sheets.SheetsFileFormat
import com.dayone.app.domain.sync.ProfileConflictResolution
import com.dayone.app.domain.sync.SYNC_FILE_DEFAULT_NAME
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.BackupReminderBanner
import com.dayone.app.ui.components.DayOneFeedbackBanner
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.components.RetainedAnimatedVisibility
import com.dayone.app.ui.components.dayOnePrimaryCtaBorder
import com.dayone.app.ui.components.dayOnePrimaryCtaButtonColors
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.TABULAR_NUMBERS_FEATURE
import com.dayone.app.ui.theme.dayOneScaffoldWindowInsets
import com.dayone.app.ui.theme.dayOneTopAppBarWindowInsets
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.tabularNumbers

private const val SYNC_LOG_TAG = "GoogleSheetsSyncScreen"

/**
 * «Διαχείριση Δεδομένων» screen for full `.zip` backup/auto-backup, offline `.xlsx`/`.csv`
 * export and import with preview/confirmation, opt-in Google Drive SAF record sync
 * (`meraproti-sync.json`, separate from `.zip` backups and excluding photos), and double-confirmed
 * full data reset.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleSheetsSyncScreen(
    uiState: GoogleSheetsSyncUiState,
    onBack: () -> Unit,
    onExport: (SheetsFileFormat, (ExportedSheetsFile) -> Unit) -> Unit,
    onSaveFullBackupZipToUri: (Uri) -> Unit,
    onFullBackupZipSaveCancelled: () -> Unit = {},
    buildShareIntent: (ExportedSheetsFile) -> android.content.Intent,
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

    val launchShare: (ExportedSheetsFile) -> Unit = { exported ->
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

            // Export Section
            item(key = "export_section") {
                DayOneSectionCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TableChart,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                AutoSizeSingleLineText(
                                    text = "Εξαγωγή & Κοινοποίηση",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    minFontSize = 13.sp,
                                    maxFontSize = 16.sp,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildAnnotatedString {
                                        val normal = SpanStyle(
                                            fontWeight = FontWeight.Normal,
                                            fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
                                        )
                                        val bold = SpanStyle(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
                                        )
                                        withStyle(normal) { append("Αποθηκευμένα: ") }
                                        withStyle(bold) { append(uiState.currentDaysCount.toString()) }
                                        withStyle(normal) { append(" ημέρες • ") }
                                        withStyle(bold) { append(uiState.currentSlotsCount.toString()) }
                                        withStyle(normal) { append(" διαστήματα ταΐσματος") }
                                    },
                                    style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Text(
                            text = "Τα .xlsx / .csv περιλαμβάνουν μόνο τις ημερήσιες καταγραφές και τα διαστήματα ταΐσματος. Το πλήρες .zip είναι μη κρυπτογραφημένο (plaintext) και περιέχει ιστορικό, προφίλ νεογνού, ρυθμίσεις και προαιρετικά τη φωτογραφία — αποθηκεύστε το μόνο σε έμπιστη τοποθεσία. Μέγιστο μέγεθος αντιγράφου: 25 MB.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Button(
                            onClick = {
                                haptic.performConfirm()
                                onExport(SheetsFileFormat.XLSX, launchShare)
                            },
                            enabled = !uiState.isWorking,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            border = dayOnePrimaryCtaBorder(enabled = !uiState.isWorking),
                            colors = dayOnePrimaryCtaButtonColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            AutoSizeSingleLineText(
                                text = "Εξαγωγή & Κοινοποίηση",
                                style = MaterialTheme.typography.labelLarge,
                                minFontSize = 11.sp,
                                maxFontSize = 14.sp,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                haptic.performConfirm()
                                onExport(SheetsFileFormat.CSV, launchShare)
                            },
                            enabled = !uiState.isWorking,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            AutoSizeSingleLineText(
                                text = "Εξαγωγή CSV",
                                style = MaterialTheme.typography.labelLarge,
                                minFontSize = 11.sp,
                                maxFontSize = 14.sp,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                haptic.performConfirm()
                                launchFullBackupZipSave()
                            },
                            enabled = !uiState.isWorking,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderZip,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            AutoSizeSingleLineText(
                                text = "Πλήρες αντίγραφο (.zip)",
                                style = MaterialTheme.typography.labelLarge,
                                minFontSize = 11.sp,
                                maxFontSize = 14.sp,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Opt-in Google Drive SAF Record-Level Sync Section
            item(key = "drive_sync_section") {
                DriveSyncCard(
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

            // In-App Backup Reminder & SAF Auto-Backup Section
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

            // Import Section & Preview
            item(key = "import_section") {
                Column {
                    DayOneSectionCard {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    AutoSizeSingleLineText(
                                        text = "Ενημέρωση ιστορικού",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        minFontSize = 13.sp,
                                        maxFontSize = 16.sp,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    AutoSizeSingleLineText(
                                        text = "Υποστηρίζονται .zip, .xlsx και .csv",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        minFontSize = 10.sp,
                                        maxFontSize = 12.sp,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Text(
                                text = "Επιλέξτε αρχείο (.zip, .xlsx ή .csv) για ενημέρωση ή επαναφορά. Θα δείτε προεπισκόπηση πριν γίνει οποιαδήποτε αλλαγή.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            OutlinedButton(
                                onClick = {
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
                                enabled = !uiState.isWorking,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                AutoSizeSingleLineText(
                                    text = "Ενημέρωση ιστορικού",
                                    style = MaterialTheme.typography.labelLarge,
                                    minFontSize = 11.sp,
                                    maxFontSize = 14.sp,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Import Preview & Strategy Confirmation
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

            // Destructive Reset Section
            item(key = "reset_section") {
                DayOneSectionCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                            AutoSizeSingleLineText(
                                text = "Διαγραφή δεδομένων",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                                minFontSize = 13.sp,
                                maxFontSize = 16.sp,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Text(
                            text = "Διαγράφει οριστικά όλες τις ημερήσιες καταγραφές, τα διαστήματα ταΐσματος, το προφίλ νεογνού, τη φωτογραφία και τα τοπικά αρχεία εξαγωγής.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        OutlinedButton(
                            onClick = { showFirstResetDialog = true },
                            enabled = !uiState.isWorking,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            AutoSizeSingleLineText(
                                text = "Διαγραφή όλων",
                                style = MaterialTheme.typography.labelLarge,
                                minFontSize = 11.sp,
                                maxFontSize = 14.sp,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showFirstResetDialog) {
        AlertDialog(
            onDismissRequest = { showFirstResetDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Διαγραφή όλων των δεδομένων;") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Θα διαγραφούν οριστικά όλες οι ημερήσιες καταγραφές, τα διαστήματα ταΐσματος, το προφίλ νεογνού, η τοπική φωτογραφία, τα αρχεία εξαγωγής/cache και οι ρυθμίσεις backup/υπενθύμισης (θα ανακληθεί και η άδεια φακέλου SAF). Συνιστάται να δημιουργήσετε πρώτα ένα πλήρες αντίγραφο (.zip).",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showFirstResetDialog = false
                        resetAcknowledged = false
                        deleteExternalAutoBackups = false
                        showSecondResetDialog = true
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(
                        text = "Συνέχεια",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showFirstResetDialog = false }) {
                    Text(
                        text = "Άκυρο",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        )
    }

    if (showSecondResetDialog) {
        val hasExternalAutoBackupFolder = !uiState.backupSettings.autoBackupTreeUri.isNullOrBlank()
        AlertDialog(
            onDismissRequest = {
                showSecondResetDialog = false
                resetAcknowledged = false
                deleteExternalAutoBackups = false
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Οριστική επιβεβαίωση") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Η ενέργεια αυτή δεν μπορεί να αναιρεθεί. Επιβεβαιώστε ότι θέλετε να επαναφέρετε πλήρως την εφαρμογή.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (hasExternalAutoBackupFolder) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { deleteExternalAutoBackups = !deleteExternalAutoBackups },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Checkbox(
                                checked = deleteExternalAutoBackups,
                                onCheckedChange = { deleteExternalAutoBackups = it },
                            )
                            Text(
                                text = "Διαγραφή και των εξωτερικών αυτόματων backup (.zip) — από προεπιλογή διατηρούνται",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { resetAcknowledged = !resetAcknowledged },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Checkbox(
                            checked = resetAcknowledged,
                            onCheckedChange = { resetAcknowledged = it },
                        )
                        Text(
                            text = "Κατανοώ ότι όλα τα δεδομένα θα διαγραφούν οριστικά",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performConfirm()
                        val shouldDeleteExternal = hasExternalAutoBackupFolder && deleteExternalAutoBackups
                        showSecondResetDialog = false
                        resetAcknowledged = false
                        deleteExternalAutoBackups = false
                        onResetAllData(shouldDeleteExternal)
                    },
                    enabled = resetAcknowledged && !uiState.isWorking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(
                        text = "Οριστική διαγραφή",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSecondResetDialog = false
                        resetAcknowledged = false
                        deleteExternalAutoBackups = false
                    },
                ) {
                    Text(
                        text = "Άκυρο",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        )
    }

    val externalCleanupWarning = uiState.externalBackupCleanupWarning
    if (externalCleanupWarning != null) {
        val canRetryCleanup = !uiState.pendingExternalBackupCleanupTreeUri.isNullOrBlank()
        AlertDialog(
            onDismissRequest = {},
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Προειδοποίηση εξωτερικών backup") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = externalCleanupWarning,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                if (canRetryCleanup) {
                    Button(
                        onClick = onRetryExternalBackupCleanup,
                        enabled = !uiState.isWorking,
                    ) {
                        Text(
                            text = "Επανάληψη διαγραφής",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Button(onClick = onAcknowledgeExternalBackupCleanupWarning) {
                        Text(
                            text = "Συνέχεια",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            dismissButton = if (canRetryCleanup) {
                {
                    TextButton(
                        onClick = onAcknowledgeExternalBackupCleanupWarning,
                        enabled = !uiState.isWorking,
                    ) {
                        Text(
                            text = "Συνέχεια",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                null
            },
        )
    }

    if (showDriveSyncOptInDialog) {
        DriveSyncOptInDialog(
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
