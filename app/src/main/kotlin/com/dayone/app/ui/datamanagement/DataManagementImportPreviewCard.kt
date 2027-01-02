package com.dayone.app.ui.datamanagement

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.ParsedSpreadsheetImport
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.buildLabelValueText
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters

/**
 * Displays a summary of a parsed `.xlsx`/`.csv` import along with `MERGE_UPSERT` / `REPLACE_ALL`
 * strategy selectors before committing changes to Room.
 */
@Composable
internal fun ImportPreviewCard(
    fileName: String,
    parsed: ParsedSpreadsheetImport,
    selectedStrategy: ImportStrategy,
    isWorking: Boolean,
    hasBackupMetadata: Boolean = false,
    hasBackupProfile: Boolean = true,
    hasBackupPhoto: Boolean = false,
    backupProfileName: String? = null,
    restoreProfileAndSettings: Boolean = false,
    formatLabel: String = parsed.format.name,
    onToggleRestoreProfileAndSettings: (Boolean) -> Unit = {},
    onSelectStrategy: (ImportStrategy) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Προεπισκόπηση Εισαγωγής",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    0.75.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "$fileName ($formatLabel)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        text = buildLabelValueText(
                            label = "Ημέρες που βρέθηκαν: ",
                            value = parsed.records.size.toString(),
                        ),
                        style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                    )
                    Text(
                        text = buildLabelValueText(
                            label = "Συνολικά διαστήματα ταΐσματος: ",
                            value = parsed.totalSlotsCount.toString(),
                        ),
                        style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                    )
                    Text(
                        text = buildLabelValueText(
                            label = "Πραγματικές ζυγίσεις: ",
                            value = parsed.actualWeightsCount.toString(),
                        ),
                        style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                    )
                    if (parsed.actualHeightsCount > 0) {
                        Text(
                            text = buildLabelValueText(
                                label = "Πραγματικές μετρήσεις ύψους: ",
                                value = parsed.actualHeightsCount.toString(),
                            ),
                            style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                        )
                    }
                    if (parsed.minDate != null && parsed.maxDate != null) {
                        Text(
                            text = buildLabelValueText(
                                label = "Εύρος: ",
                                value = "${GreekFormatters.formatShortDate(parsed.minDate)} – ${GreekFormatters.formatShortDate(parsed.maxDate)}",
                            ),
                            style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (hasBackupMetadata) {
                val profileDetail = buildString {
                    if (!hasBackupProfile) {
                        append("Ρυθμίσεις backup. Το αντίγραφο δεν περιέχει προφίλ νεογνού (σε πλήρη αντικατάσταση διαγράφεται το τοπικό προφίλ· σε συγχώνευση διατηρείται).")
                    } else {
                        if (!backupProfileName.isNullOrBlank()) {
                            append("Προφίλ «")
                            append(backupProfileName)
                            append("», ρυθμίσεις")
                        } else {
                            append("Προφίλ νεογνού & ρυθμίσεις backup")
                        }
                        if (hasBackupPhoto) {
                            append(" και φωτογραφία προφίλ")
                        }
                        append('.')
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        0.75.dp,
                        if (restoreProfileAndSettings) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleRestoreProfileAndSettings(!restoreProfileAndSettings) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Checkbox(
                            checked = restoreProfileAndSettings,
                            onCheckedChange = onToggleRestoreProfileAndSettings,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Επαναφορά προφίλ & ρυθμίσεων",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = profileDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Text(
                text = "Στρατηγική ενημέρωσης",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )

            StrategyOptionRow(
                title = "Συγχώνευση / Ενημέρωση (Upsert ανά ημερομηνία)",
                subtitle = "Ενημερώνει τις ημερομηνίες του αρχείου (αντικαθιστώντας τα slots τους) και προσθέτει νέες χωρίς να διαγράφει άλλες τοπικές ημέρες.",
                selected = selectedStrategy == ImportStrategy.MERGE_UPSERT,
                onClick = { onSelectStrategy(ImportStrategy.MERGE_UPSERT) },
            )

            StrategyOptionRow(
                title = "Πλήρης αντικατάσταση ιστορικού",
                subtitle = "Καθαρίζει όλες τις υπάρχουσες ημερήσιες καταχωρήσεις και φορτώνει ακριβώς τα δεδομένα του αρχείου.",
                selected = selectedStrategy == ImportStrategy.REPLACE_ALL,
                onClick = { onSelectStrategy(ImportStrategy.REPLACE_ALL) },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    enabled = !isWorking,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    AutoSizeSingleLineText(
                        text = "Ακύρωση",
                        style = MaterialTheme.typography.labelLarge,
                        minFontSize = 11.sp,
                        maxFontSize = 14.sp,
                    )
                }
                Button(
                    onClick = {
                        haptic.performConfirm()
                        onConfirm()
                    },
                    enabled = !isWorking,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    AutoSizeSingleLineText(
                        text = "Επιβεβαίωση",
                        style = MaterialTheme.typography.labelLarge,
                        minFontSize = 11.sp,
                        maxFontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun StrategyOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val backgroundColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = DayOneMotion.fastTween(),
        label = "strategy_bg_color",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        },
        animationSpec = DayOneMotion.fastTween(),
        label = "strategy_border_color",
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = backgroundColor,
        border = BorderStroke(
            width = if (selected) 1.25.dp else 0.75.dp,
            color = borderColor,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
