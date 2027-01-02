package com.dayone.app.ui.datamanagement

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.backup.ALLOWED_BACKUP_INTERVAL_DAYS
import com.dayone.app.domain.backup.BackupSettings
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneFeedbackBanner
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.components.dayOnePrimaryCtaBorder
import com.dayone.app.ui.components.dayOnePrimaryCtaButtonColors
import com.dayone.app.ui.theme.tabularNumbers
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SHEET_DATE_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm", Locale.US)

internal fun formatDataManagementDateTime(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs)
        .atZone(ZoneId.systemDefault())
        .format(SHEET_DATE_TIME_FORMATTER)

/**
 * Configuration card for in-app backup reminders (no notifications permission) and optional
 * offline SAF `.zip` auto-backup with WorkManager.
 */
@Composable
internal fun BackupAutomationCard(
    settings: BackupSettings,
    isWorking: Boolean,
    onToggleReminder: (Boolean) -> Unit,
    onSelectReminderInterval: (Int) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onSelectAutoBackupInterval: (Int) -> Unit,
    onPickSafFolder: () -> Unit,
    onRunBackupNow: () -> Unit,
    onDismissAutoBackupError: () -> Unit,
) {
    val lastBackupLabel = if (settings.lastBackupEpochMs > 0L) {
        "Τελευταίο backup: ${formatDataManagementDateTime(settings.lastBackupEpochMs)}"
    } else {
        "Τελευταίο backup: Ποτέ"
    }

    val folderLabel = settings.autoBackupFolderDisplayName
        ?: settings.autoBackupTreeUri?.let { "Επιλεγμένος" }
        ?: "Κανένας"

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
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    AutoSizeSingleLineText(
                        text = "Υπενθύμιση & Αυτόματο Backup",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        minFontSize = 12.sp,
                        maxFontSize = 16.sp,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = lastBackupLabel,
                        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (settings.lastAutoBackupError != null) {
                DayOneFeedbackBanner(
                    text = settings.lastAutoBackupError,
                    isError = true,
                    onDismiss = onDismissAutoBackupError,
                    dismissLabel = "OK",
                )
            }

            // In-app reminder toggle + intervals
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Υπενθύμιση backup",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Μόνο εντός εφαρμογής",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = settings.reminderEnabled,
                    onCheckedChange = onToggleReminder,
                    enabled = !isWorking,
                )
            }

            if (settings.reminderEnabled) {
                IntervalChipRow(
                    selectedDays = settings.reminderIntervalDays,
                    enabled = !isWorking,
                    onSelectDays = onSelectReminderInterval,
                )
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )

            // SAF Auto-backup toggle + intervals
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Αυτόματο backup (.zip)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Τοπικά σε φάκελο SAF",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = settings.autoBackupEnabled,
                    onCheckedChange = onToggleAutoBackup,
                    enabled = !isWorking,
                )
            }

            IntervalChipRow(
                selectedDays = settings.autoBackupIntervalDays,
                enabled = !isWorking,
                onSelectDays = onSelectAutoBackupInterval,
            )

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
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Φάκελος: $folderLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onPickSafFolder,
                    enabled = !isWorking,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                ) {
                    AutoSizeSingleLineText(
                        text = if (settings.autoBackupTreeUri == null) "Επιλογή φακέλου" else "Αλλαγή φακέλου",
                        style = MaterialTheme.typography.labelLarge,
                        minFontSize = 10.sp,
                        maxFontSize = 13.sp,
                    )
                }

                Button(
                    onClick = onRunBackupNow,
                    enabled = !isWorking && !settings.autoBackupTreeUri.isNullOrBlank(),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    border = dayOnePrimaryCtaBorder(
                        enabled = !isWorking && !settings.autoBackupTreeUri.isNullOrBlank(),
                    ),
                    colors = dayOnePrimaryCtaButtonColors(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Backup,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    AutoSizeSingleLineText(
                        text = "Backup τώρα",
                        style = MaterialTheme.typography.labelLarge,
                        minFontSize = 10.sp,
                        maxFontSize = 13.sp,
                    )
                }
            }

            Text(
                text = "Τα αυτόματα backup (.zip) είναι μη κρυπτογραφημένα (plaintext) και περιέχουν ιστορικό, προφίλ, ρυθμίσεις και προαιρετικά φωτογραφία. Αν ο φάκελος SAF συγχρονίζεται σε cloud πάροχο (π.χ. Google Drive), τα αρχεία ενδέχεται να ανέβουν εκτός συσκευής. Διατηρούνται έως 5 αυτόματα αντίγραφα (meraproti_autobackup_*.zip) χωρίς διαγραφή χειροκίνητων ή άλλων αρχείων. Μέγιστο μέγεθος αντιγράφου: 25 MB.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun IntervalChipRow(
    selectedDays: Int,
    enabled: Boolean,
    onSelectDays: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ALLOWED_BACKUP_INTERVAL_DAYS.forEach { days ->
            FilterChip(
                selected = selectedDays == days,
                enabled = enabled,
                onClick = { onSelectDays(days) },
                label = {
                    AutoSizeSingleLineText(
                        text = "$days ημ.",
                        style = MaterialTheme.typography.labelMedium,
                        minFontSize = 10.sp,
                        maxFontSize = 12.sp,
                    )
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
