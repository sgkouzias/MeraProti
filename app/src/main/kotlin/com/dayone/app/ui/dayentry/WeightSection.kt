package com.dayone.app.ui.dayentry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.components.trendIcon
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.styleWeightGramsAndKg
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters

internal const val WEIGHT_PREVIOUS_INFO_BANNER_TAG = "weight_previous_info_banner"

/**
 * Weight entry section displaying carried-forward weight banners, gram input with live kg preview,
 * weight-delta chips, and today's weight clear action.
 */
@Composable
internal fun WeightSection(
    uiState: DayEntryUiState,
    onWeightGramsChange: (String) -> Unit,
    onClearTodayWeight: () -> Unit,
) {
    DayOneSectionCard {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .dayOneAnimateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Βάρος νεογνού",
                style = MaterialTheme.typography.titleMedium,
            )

            val carriedWeight = uiState.effectiveWeight
            if (!uiState.isActualWeightSavedToday && carriedWeight != null) {
                val styledCarriedWeight = remember(carriedWeight.grams) {
                    styleWeightGramsAndKg(
                        "${GreekFormatters.formatWeightGramsAndKg(carriedWeight.grams)} — Δεν έχει καταχωρηθεί νέα μέτρηση σήμερα.",
                    )
                }
                PreviousMeasurementInfoBanner(
                    title = "Από προηγούμενη ζύγιση (${GreekFormatters.formatShortDate(carriedWeight.measuredOnDate)})",
                    body = styledCarriedWeight,
                    modifier = Modifier.testTag(WEIGHT_PREVIOUS_INFO_BANNER_TAG),
                )
            }

            OutlinedTextField(
                value = uiState.weightGramsText,
                onValueChange = onWeightGramsChange,
                enabled = !uiState.isViewOnly,
                readOnly = uiState.isViewOnly,
                colors = OutlinedTextFieldDefaults.colors(
                    disabledTextColor = MaterialTheme.colorScheme.onSurface,
                    disabledBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    disabledSuffixColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    disabledSupportingTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    disabledPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                textStyle = MaterialTheme.typography.bodyLarge.tabularNumbers().copy(
                    fontWeight = FontWeight.SemiBold,
                ),
                label = { Text("Νέα σημερινή ζύγιση (γραμμάρια)") },
                placeholder = { Text("π.χ. 3450") },
                suffix = {
                    Text(
                        text = "g",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                supportingText = {
                    val kgLabel = uiState.previewWeightKgLabel
                    Text(
                        text = if (kgLabel != null) {
                            "Αντιστοιχεί σε $kgLabel (Πραγματική ζύγιση)"
                        } else {
                            "Αφήστε κενό αν δεν έγινε ζύγιση σήμερα"
                        },
                        style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (uiState.isActualWeightSavedToday) {
                val weightDelta = uiState.weightDelta
                val weightDeltaLabel = uiState.weightDeltaLabel
                if (weightDelta != null && weightDeltaLabel != null) {
                    val isNegative = weightDelta.primaryDeltaGrams < 0
                    val iconTint = if (isNegative) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.dayOneColors.weight
                    }
                    MeasurementDeltaBanner(
                        icon = weightDelta.trendIcon(),
                        deltaLabel = weightDeltaLabel,
                        iconTint = iconTint,
                    )
                }

                if (!uiState.isViewOnly) {
                    ClearMeasurementButton(
                        label = "Καθαρισμός ζύγισης",
                        onClick = onClearTodayWeight,
                    )
                }
            }
        }
    }
}
