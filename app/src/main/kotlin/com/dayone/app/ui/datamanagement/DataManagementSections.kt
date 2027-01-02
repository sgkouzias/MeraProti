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
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.components.dayOnePrimaryCtaBorder
import com.dayone.app.ui.components.dayOnePrimaryCtaButtonColors
import com.dayone.app.ui.theme.TABULAR_NUMBERS_FEATURE
import com.dayone.app.ui.theme.tabularNumbers

/**
 * Card offering spreadsheet exports (`.xlsx`, `.csv`) and manual full plaintext `.zip` backup.
 */
@Composable
internal fun ExportDataSectionCard(
    daysCount: Int,
    slotsCount: Int,
    isWorking: Boolean,
    onExportFormat: (SpreadsheetFileFormat) -> Unit,
    onSaveFullBackupZip: () -> Unit,
) {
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
                            withStyle(bold) { append(daysCount.toString()) }
                            withStyle(normal) { append(" ημέρες • ") }
                            withStyle(bold) { append(slotsCount.toString()) }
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
                onClick = { onExportFormat(SpreadsheetFileFormat.XLSX) },
                enabled = !isWorking,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                border = dayOnePrimaryCtaBorder(enabled = !isWorking),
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
                onClick = { onExportFormat(SpreadsheetFileFormat.CSV) },
                enabled = !isWorking,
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
                onClick = onSaveFullBackupZip,
                enabled = !isWorking,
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

/**
 * Card allowing the user to pick a `.zip`, `.xlsx`, or `.csv` file for previewed import/restore.
 */
@Composable
internal fun ImportHistorySectionCard(
    isWorking: Boolean,
    onPickImportFile: () -> Unit,
) {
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
                onClick = onPickImportFile,
                enabled = !isWorking,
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
}

/**
 * Card exposing the double-confirmed destructive reset action for all local application data.
 */
@Composable
internal fun DestructiveResetSectionCard(
    isWorking: Boolean,
    onRequestReset: () -> Unit,
) {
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
                onClick = onRequestReset,
                enabled = !isWorking,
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
