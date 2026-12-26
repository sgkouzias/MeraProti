package com.dayone.app.ui.dayentry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.components.trendIcon
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.styleWeightDelta
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters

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
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.dayOneColors.heightContainer.copy(alpha = 0.8f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.dayOneColors.onHeightContainer,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Από προηγούμενη μέτρηση (${GreekFormatters.formatShortDate(carriedHeight.measuredOnDate)})",
                                style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                                color = MaterialTheme.dayOneColors.onHeightContainer,
                            )
                            Text(
                                text = "${GreekFormatters.formatHeight(carriedHeight.heightMm)} — Δεν έχει καταχωρηθεί νέα μέτρηση σήμερα.",
                                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                                color = MaterialTheme.dayOneColors.onHeightContainer,
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = uiState.heightCmText,
                onValueChange = onHeightCmChange,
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
                    val containerColor = if (isNegative) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.dayOneColors.heightContainer
                    }
                    val contentColor = if (isNegative) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.dayOneColors.onHeightContainer
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = containerColor,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = heightDelta.trendIcon(),
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(16.dp),
                            )
                            val styledDelta = remember(heightDeltaLabel) {
                                styleWeightDelta(heightDeltaLabel)
                            }
                            AutoSizeSingleLineText(
                                text = styledDelta,
                                style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                                    lineHeight = 1.35.em,
                                ),
                                color = contentColor,
                                minFontSize = 9.5.sp,
                                maxFontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                val clearButtonAutoSize = remember {
                    TextAutoSize.StepBased(
                        minFontSize = 11.sp,
                        maxFontSize = 14.sp,
                        stepSize = 0.5.sp,
                    )
                }

                TextButton(
                    onClick = onClearTodayHeight,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Καθαρισμός ύψους",
                        style = MaterialTheme.typography.labelLarge.copy(
                            lineHeight = 1.35.em,
                        ),
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = clearButtonAutoSize,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}
