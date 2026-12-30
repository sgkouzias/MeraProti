package com.dayone.app.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.sync.DriveSyncSettings
import com.dayone.app.domain.sync.ProfileConflictPrompt
import com.dayone.app.domain.sync.ProfileConflictResolution
import com.dayone.app.domain.sync.SYNC_FILE_DEFAULT_NAME
import com.dayone.app.domain.sync.SyncInfantRecord
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneFeedbackBanner
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LAST_SYNC_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm", Locale.US)

internal const val PROFILE_CONFLICT_DIALOG_TAG = "profile_conflict_dialog"
internal const val DRIVE_SYNC_WARNING_BANNER_TAG = "drive_sync_warning_banner"
internal const val DRIVE_SYNC_TITLE_TAG = "drive_sync_title"
internal const val DRIVE_SYNC_SUBTITLE_TAG = "drive_sync_subtitle"
internal const val DRIVE_SYNC_PICK_BUTTON_TEXT_TAG = "drive_sync_pick_button_text"
internal const val DRIVE_SYNC_NOW_BUTTON_TEXT_TAG = "drive_sync_now_button_text"
internal const val DRIVE_SYNC_OPT_IN_DIALOG_TAG = "drive_sync_opt_in_dialog"
internal const val DRIVE_SYNC_CREATE_BUTTON_TEXT_TAG = "drive_sync_create_button_text"
internal const val DRIVE_SYNC_EXISTING_BUTTON_TEXT_TAG = "drive_sync_existing_button_text"
internal const val DRIVE_SYNC_CANCEL_BUTTON_TAG = "drive_sync_cancel_button"

/**
 * Configuration card for opt-in record-level synchronization via a shared `meraproti-sync.json`
 * document in the user's own Google Drive (SAF). Strictly separate from auto-backup `.zip` files
 * and excludes profile photos.
 *
 * Uses adaptive wrapping and responsive button stacking (`BoxWithConstraints`) so titles,
 * status labels, and buttons never truncate at narrow widths (`320.dp`), large font scales
 * (`1.5f`), or landscape viewports.
 */
@Composable
internal fun DriveSyncCard(
    settings: DriveSyncSettings,
    isWorking: Boolean,
    isSyncing: Boolean,
    onToggleSync: (Boolean) -> Unit,
    onCreateOrPickFile: () -> Unit,
    onSyncNow: () -> Unit,
    onDismissError: () -> Unit,
) {
    val busy = isWorking || isSyncing
    val subtitle = when {
        !settings.syncEnabled -> "Απενεργοποιημένος (προαιρετικό)"
        settings.isPermissionRevoked || settings.lastSyncError != null -> "Δεν συγχρονίστηκε"
        settings.lastSyncSuccessEpochMs > 0L -> {
            val formatted = Instant.ofEpochMilli(settings.lastSyncSuccessEpochMs)
                .atZone(ZoneId.systemDefault())
                .format(LAST_SYNC_FORMATTER)
            "Τελευταίος: $formatted"
        }
        else -> "Ενεργός — αναμένει συγχρονισμό"
    }

    val statusIcon = when {
        !settings.syncEnabled -> Icons.Rounded.CloudOff
        settings.isPermissionRevoked || settings.lastSyncError != null -> Icons.Rounded.WarningAmber
        settings.lastSyncSuccessEpochMs > 0L -> Icons.Rounded.CloudDone
        else -> Icons.Rounded.CloudSync
    }

    val fileLabel = settings.syncFileDisplayName
        ?: settings.syncFileUri?.let { SYNC_FILE_DEFAULT_NAME }
        ?: "Κανένα"

    val pickButtonLabel = if (settings.syncFileUri == null) "Ενεργοποίηση" else "Αλλαγή αρχείου"
    val syncNowLabel = if (isSyncing) "Συγχρονισμός…" else "Συγχρονισμός τώρα"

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
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = if (settings.syncEnabled && (settings.lastSyncError != null || settings.isPermissionRevoked)) {
                        MaterialTheme.dayOneColors.onWarningContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Συγχρονισμός γονέων",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        softWrap = true,
                        modifier = Modifier.testTag(DRIVE_SYNC_TITLE_TAG),
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                        color = if (settings.syncEnabled && (settings.lastSyncError != null || settings.isPermissionRevoked)) {
                            MaterialTheme.dayOneColors.onWarningContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 3,
                        softWrap = true,
                        modifier = Modifier.testTag(DRIVE_SYNC_SUBTITLE_TAG),
                    )
                }
                Switch(
                    checked = settings.syncEnabled,
                    onCheckedChange = onToggleSync,
                    enabled = !busy,
                )
            }

            if (settings.lastSyncError != null) {
                DayOneFeedbackBanner(
                    text = settings.lastSyncError,
                    isError = true,
                    onDismiss = onDismissError,
                    dismissLabel = "OK",
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    0.75.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Αρχείο: $fileLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        softWrap = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            val fontScale = LocalDensity.current.fontScale
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val useSideBySideButtons = maxWidth >= 340.dp && fontScale <= 1.15f
                if (useSideBySideButtons) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DriveSyncPickButton(
                            label = pickButtonLabel,
                            enabled = !busy,
                            onClick = onCreateOrPickFile,
                            modifier = Modifier.weight(1f),
                        )
                        DriveSyncNowButton(
                            label = syncNowLabel,
                            enabled = !busy && settings.syncEnabled && !settings.syncFileUri.isNullOrBlank(),
                            onClick = onSyncNow,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DriveSyncPickButton(
                            label = pickButtonLabel,
                            enabled = !busy,
                            onClick = onCreateOrPickFile,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        DriveSyncNowButton(
                            label = syncNowLabel,
                            enabled = !busy && settings.syncEnabled && !settings.syncFileUri.isNullOrBlank(),
                            onClick = onSyncNow,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Text(
                text = "Offline-first: ο συγχρονισμός είναι προαιρετικός και χρησιμοποιεί το δικό σας κοινόχρηστο αρχείο ($SYNC_FILE_DEFAULT_NAME) στο Google Drive μέσω SAF — χωρίς server και χωρίς λογαριασμούς στην εφαρμογή. Είναι εντελώς ξεχωριστός από το αυτόματο backup (.zip) και δεν περιλαμβάνει φωτογραφίες. Η απενεργοποίηση σταματά τον συγχρονισμό αφήνοντας το αρχείο στο Drive ως έχει.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DriveSyncPickButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            softWrap = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(DRIVE_SYNC_PICK_BUTTON_TEXT_TAG),
        )
    }
}

@Composable
private fun DriveSyncNowButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Sync,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            softWrap = true,
            modifier = Modifier.testTag(DRIVE_SYNC_NOW_BUTTON_TEXT_TAG),
        )
    }
}

/**
 * Opt-in privacy disclosure dialog shown before linking a shared `meraproti-sync.json` file.
 * Clearly documents plaintext storage, what leaves the device (no photos), and dual-parent setup.
 */
@Composable
internal fun DriveSyncOptInDialog(
    onCreateNewFile: () -> Unit,
    onPickExistingFile: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.testTag(DRIVE_SYNC_OPT_IN_DIALOG_TAG),
        title = { Text("Προαιρετικός συγχρονισμός γονέων") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Η Μέρα Πρώτη παραμένει offline-first (χωρίς server και χωρίς λογαριασμό). Αν ενεργοποιήσετε τον συγχρονισμό:",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "• Τι φεύγει από τη συσκευή: προφίλ (όνομα, φύλο, ημερομηνία γέννησης), θηλασμοί, βάρος, ύψος, πάνες και σημειώσεις. Οι φωτογραφίες ΔΕΝ συγχρονίζονται.\n• Πού αποθηκεύεται: στο αρχείο $SYNC_FILE_DEFAULT_NAME που επιλέγετε στο δικό σας Google Drive (εντελώς ξεχωριστό από τα backup .zip).\n• Προειδοποίηση ιδιωτικότητας: το αρχείο είναι απλό κείμενο (plaintext, μη κρυπτογραφημένο). Μοιραστείτε το μόνο με τον άλλο γονέα με δικαίωμα επεξεργασίας.\n• Ασφάλεια: πριν την πρώτη συγχώνευση λαμβάνεται αυτόματα τοπικό backup .zip.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onCreateNewFile,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Δημιουργία νέου αρχείου",
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(DRIVE_SYNC_CREATE_BUTTON_TEXT_TAG),
                    )
                }
                OutlinedButton(
                    onClick = onPickExistingFile,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Επιλογή υπάρχοντος αρχείου",
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(DRIVE_SYNC_EXISTING_BUTTON_TEXT_TAG),
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.End)
                        .testTag(DRIVE_SYNC_CANCEL_BUTTON_TAG),
                ) {
                    Text("Άκυρο")
                }
            }
        },
    )
}

/**
 * Conflict resolution dialog (*«Ποιο προφίλ κρατάμε;»*) shown when both devices hold active
 * infant profiles with different UUIDs prior to their first successful merge.
 */
@Composable
internal fun ProfileConflictDialog(
    conflict: ProfileConflictPrompt,
    onResolve: (ProfileConflictResolution) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.testTag(PROFILE_CONFLICT_DIALOG_TAG),
        title = { Text("Ποιο προφίλ κρατάμε;") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Και οι δύο συσκευές έχουν διαφορετικό προφίλ μωρού πριν τον πρώτο συγχρονισμό. Επιλέξτε ποιο να διατηρηθεί (η τοπική φωτογραφία παραμένει στη συσκευή).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ProfileOptionSummary(title = "Τοπικό προφίλ", profile = conflict.localProfile)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ProfileOptionSummary(title = "Προφίλ αρχείου (Drive)", profile = conflict.remoteProfile)
            }
        },
        confirmButton = {
            Button(onClick = { onResolve(ProfileConflictResolution.KEEP_LOCAL) }) {
                Text(
                    text = "Τοπικό",
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onDismiss) {
                    Text("Άκυρο")
                }
                OutlinedButton(onClick = { onResolve(ProfileConflictResolution.KEEP_REMOTE) }) {
                    Text(
                        text = "Του αρχείου",
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        },
    )
}

@Composable
private fun ProfileOptionSummary(
    title: String,
    profile: SyncInfantRecord,
) {
    val nameText = profile.name.trim().ifEmpty { "(Χωρίς όνομα)" }
    val genderText = when (profile.gender) {
        BabyGender.BOY -> "Αγόρι"
        BabyGender.GIRL -> "Κορίτσι"
        null -> "Χωρίς φύλο"
    }
    val dobText = profile.birthDate?.let(GreekFormatters::formatFullDate) ?: "Χωρίς ημ. γέννησης"
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "$nameText • $genderText • $dobText",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Discreet clickable banner shown on the calendar when opt-in Drive sync failed or needs attention. */
@Composable
internal fun DriveSyncWarningBanner(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.dayOneColors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.warningContainer,
        border = BorderStroke(0.75.dp, colors.warningBorder.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenSettings)
            .testTag(DRIVE_SYNC_WARNING_BANNER_TAG),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = colors.onWarningContainer,
                modifier = Modifier.size(18.dp),
            )
            AutoSizeSingleLineText(
                text = "Δεν συγχρονίστηκε — Πατήστε για έλεγχο",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = colors.onWarningContainer,
                minFontSize = 9.5.sp,
                maxFontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
