package com.dayone.app.ui.datamanagement

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** First step of the double-confirmed destructive reset dialog. */
@Composable
internal fun ResetFirstConfirmationDialog(
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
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
                onClick = onContinue,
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
            TextButton(onClick = onDismiss) {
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

/** Second step of the double-confirmed destructive reset dialog with optional external backup cleanup. */
@Composable
internal fun ResetSecondConfirmationDialog(
    hasExternalAutoBackupFolder: Boolean,
    deleteExternalAutoBackups: Boolean,
    resetAcknowledged: Boolean,
    isWorking: Boolean,
    onToggleDeleteExternal: (Boolean) -> Unit,
    onToggleAcknowledged: (Boolean) -> Unit,
    onConfirmReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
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
                            .clickable { onToggleDeleteExternal(!deleteExternalAutoBackups) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Checkbox(
                            checked = deleteExternalAutoBackups,
                            onCheckedChange = onToggleDeleteExternal,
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
                        .clickable { onToggleAcknowledged(!resetAcknowledged) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Checkbox(
                        checked = resetAcknowledged,
                        onCheckedChange = onToggleAcknowledged,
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
                onClick = onConfirmReset,
                enabled = resetAcknowledged && !isWorking,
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
            TextButton(onClick = onDismiss) {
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

/** Warning dialog shown when deleting external SAF auto-backup `.zip` archives failed after reset. */
@Composable
internal fun ExternalBackupCleanupWarningDialog(
    warningMessage: String,
    canRetryCleanup: Boolean,
    isWorking: Boolean,
    onRetryCleanup: () -> Unit,
    onAcknowledge: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Προειδοποίηση εξωτερικών backup") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = warningMessage,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            if (canRetryCleanup) {
                Button(
                    onClick = onRetryCleanup,
                    enabled = !isWorking,
                ) {
                    Text(
                        text = "Επανάληψη διαγραφής",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Button(onClick = onAcknowledge) {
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
                    onClick = onAcknowledge,
                    enabled = !isWorking,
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
