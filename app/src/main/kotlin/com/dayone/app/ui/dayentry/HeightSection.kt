package com.dayone.app.ui.dayentry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.components.trendIcon
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters

internal const val HEIGHT_PREVIOUS_INFO_BANNER_TAG = "height_previous_info_banner"

/**
 * Height (length) entry section displaying carried-forward measurement banners, cm input with live
 * formatted `cm`/`m` preview, non-blocking extreme-jump warnings, delta pills, and clear action.
 */
@Composable
internal fun HeightSection(
    uiState: DayEntryUiState,
    onHeightCmChange: (String) -> Unit,
    onClearTodayHeight: () -> Unit,
) {
    DayOneSectionCard {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .dayOneAnimateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Ύψος (μήκος)",
                style = MaterialTheme.typography.titleMedium,
            )

            val carriedHeight = uiState.effectiveHeight
            if (!uiState.isActualHeightSavedToday && carriedHeight != null) {
                PreviousMeasurementInfoBanner(
                    title = "Από προηγούμενη μέτρηση (${GreekFormatters.formatShortDate(carriedHeight.measuredOnDate)})",
                    body = "${GreekFormatters.formatHeight(carriedHeight.heightMm)} — Δεν έχει καταχωρηθεί νέα μέτρηση σήμερα.",
                    modifier = Modifier.testTag(HEIGHT_PREVIOUS_INFO_BANNER_TAG),
                )
            }

            OutlinedTextField(
                value = uiState.heightCmText,
                onValueChange = onHeightCmChange,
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
                label = { Text("Νέα σημερινή μέτρηση ύψους (cm)") },
                placeholder = { Text("π.χ. 52 ή 105") },
                suffix = {
                    Text(
                        text = "cm",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                isError = uiState.heightValidationError != null,
                supportingText = {
                    val error = uiState.heightValidationError
                    val previewLabel = uiState.previewHeightLabel
                    Text(
                        text = when {
                            error != null -> error
                            previewLabel != null -> "Εμφάνιση: $previewLabel (Πραγματική μέτρηση)"
                            else -> "Αφήστε κενό αν δεν έγινε μέτρηση σήμερα"
                        },
                        style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            val jumpWarning = uiState.heightJumpWarningMessage
            if (jumpWarning != null && uiState.heightValidationError == null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp),
                        )
                        Text(
                            text = jumpWarning,
                            style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (uiState.isActualHeightSavedToday) {
                val heightDelta = uiState.heightDelta
                val heightDeltaLabel = uiState.heightDeltaLabel
                if (heightDelta != null && heightDeltaLabel != null) {
                    val isNegative = heightDelta.primaryDeltaMm < 0
                    val iconTint = if (isNegative) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.dayOneColors.height
                    }
                    MeasurementDeltaBanner(
                        icon = heightDelta.trendIcon(),
                        deltaLabel = heightDeltaLabel,
                        iconTint = iconTint,
                    )
                }

                if (!uiState.isViewOnly) {
                    ClearMeasurementButton(
                        label = "Καθαρισμός ύψους",
                        onClick = onClearTodayHeight,
                    )
                }
            }
        }
    }
}
