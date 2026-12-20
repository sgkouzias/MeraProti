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
import com.dayone.app.ui.theme.styleWeightGramsAndKg
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters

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
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.dayOneColors.weightContainer.copy(alpha = 0.8f),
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
                            tint = MaterialTheme.dayOneColors.onWeightContainer,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Από προηγούμενη ζύγιση (${GreekFormatters.formatShortDate(carriedWeight.measuredOnDate)})",
                                style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                                color = MaterialTheme.dayOneColors.onWeightContainer,
                            )
                            val styledCarriedWeight = remember(carriedWeight.grams) {
                                styleWeightGramsAndKg(
                                    "${GreekFormatters.formatWeightGramsAndKg(carriedWeight.grams)} — Δεν έχει καταχωρηθεί νέα μέτρηση σήμερα.",
                                )
                            }
                            Text(
                                text = styledCarriedWeight,
                                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                                color = MaterialTheme.dayOneColors.onWeightContainer,
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = uiState.weightGramsText,
                onValueChange = onWeightGramsChange,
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
                    val containerColor = if (isNegative) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.dayOneColors.weightContainer
                    }
                    val contentColor = if (isNegative) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.dayOneColors.onWeightContainer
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
                                imageVector = weightDelta.trendIcon(),
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(16.dp),
                            )
                            val styledDelta = remember(weightDeltaLabel) {
                                styleWeightDelta(weightDeltaLabel)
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
                    onClick = onClearTodayWeight,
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
                        text = "Καθαρισμός ζύγισης",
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
