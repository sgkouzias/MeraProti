package com.dayone.app.ui.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.components.SummaryShareDialog
import com.dayone.app.ui.components.trendIcon
import com.dayone.app.ui.share.SummarySharePayload
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.styleLeadingMetric
import com.dayone.app.ui.theme.tabularNumbers

/**
 * Displays monthly KPI cards (with «Ηλικία σήμερα» placed first on the left strictly in the
 * current month, replacing «Ημέρες»), latest weight, and a share trigger opening
 * [SummaryShareDialog] with the monthly header (`boldLineCount = 2`).
 */
@Composable
internal fun MonthlySummaryCard(
    uiState: CalendarUiState,
    isDarkTheme: Boolean,
) {
    var showPeriodShareDialog by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    DayOneSectionCard {
        Column(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 16.dp)
                .dayOneAnimateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AutoSizeSingleLineText(
                    text = "Σύνοψη μήνα (${uiState.monthYearLabel})",
                    style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurface,
                    minFontSize = 12.sp,
                    maxFontSize = 16.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        haptic.performConfirm()
                        showPeriodShareDialog = true
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Κοινοποίηση σύνοψης μήνα",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            val todayAgeLabel = uiState.todayAgeLabel
            val showTodayAgeChip = uiState.isCurrentMonth && todayAgeLabel != null
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showTodayAgeChip) {
                    SummaryStatChip(
                        label = "Ηλικία σήμερα",
                        value = todayAgeLabel,
                        valueColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1.06f)
                            .testTag("monthly_summary_age_today"),
                    )
                }
                SummaryStatChip(
                    label = "Θηλασμοί",
                    value = uiState.monthTotalFeedings.toString(),
                    valueColor = MaterialTheme.dayOneColors.feedings,
                    modifier = Modifier
                        .weight(if (showTodayAgeChip) 0.86f else 1f)
                        .testTag("monthly_summary_feedings"),
                )
                SummaryStatChip(
                    label = "Συμπλήρωμα",
                    value = "${uiState.monthTotalSupplementMl} ml",
                    valueColor = MaterialTheme.dayOneColors.supplement,
                    modifier = Modifier
                        .weight(if (showTodayAgeChip) 1.08f else 1f)
                        .testTag("monthly_summary_supplement"),
                )
            }

            val latestWeight = uiState.latestDisplayWeight
            if (latestWeight != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.dayOneColors.weightContainer.copy(
                        alpha = if (isDarkTheme) 0.78f else 0.68f,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .dayOneAnimateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            uiState.latestWeightSubtitle?.let { weightSubtitle ->
                                AutoSizeSingleLineText(
                                    text = weightSubtitle,
                                    style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                                        fontWeight = FontWeight.Normal,
                                        lineHeight = 1.35.em,
                                        letterSpacing = (-0.1).sp,
                                    ),
                                    color = MaterialTheme.dayOneColors.onWeightContainer.copy(alpha = 0.85f),
                                    minFontSize = 10.sp,
                                    maxFontSize = 12.sp,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            uiState.latestWeightStyledText?.let { styledWeightText ->
                                AutoSizeSingleLineText(
                                    text = styledWeightText,
                                    style = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                                        lineHeight = 1.35.em,
                                    ),
                                    color = MaterialTheme.dayOneColors.onWeightContainer,
                                    minFontSize = 13.sp,
                                    maxFontSize = 16.sp,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        val latestDelta = uiState.latestWeightDelta
                        val styledDeltaText = uiState.latestWeightDeltaStyledText
                        if (latestDelta != null && styledDeltaText != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = latestDelta.trendIcon(),
                                    contentDescription = null,
                                    tint = MaterialTheme.dayOneColors.onWeightContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                                AutoSizeSingleLineText(
                                    text = styledDeltaText,
                                    style = MaterialTheme.typography.labelSmall.tabularNumbers().copy(
                                        lineHeight = 1.35.em,
                                    ),
                                    color = MaterialTheme.dayOneColors.onWeightContainer,
                                    minFontSize = 9.5.sp,
                                    maxFontSize = 12.sp,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            val latestHeight = uiState.latestDisplayHeight
            if (latestHeight != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.dayOneColors.heightContainer.copy(
                        alpha = if (isDarkTheme) 0.78f else 0.68f,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("monthly_summary_height"),
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .dayOneAnimateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            uiState.latestHeightSubtitle?.let { heightSubtitle ->
                                AutoSizeSingleLineText(
                                    text = heightSubtitle,
                                    style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                                        fontWeight = FontWeight.Normal,
                                        lineHeight = 1.35.em,
                                        letterSpacing = (-0.1).sp,
                                    ),
                                    color = MaterialTheme.dayOneColors.onHeightContainer.copy(alpha = 0.85f),
                                    minFontSize = 10.sp,
                                    maxFontSize = 12.sp,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            uiState.latestHeightStyledText?.let { styledHeightText ->
                                AutoSizeSingleLineText(
                                    text = styledHeightText,
                                    style = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                                        lineHeight = 1.35.em,
                                    ),
                                    color = MaterialTheme.dayOneColors.onHeightContainer,
                                    minFontSize = 13.sp,
                                    maxFontSize = 16.sp,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        val latestHeightDelta = uiState.latestHeightDelta
                        val styledHeightDeltaText = uiState.latestHeightDeltaStyledText
                        if (latestHeightDelta != null && styledHeightDeltaText != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = latestHeightDelta.trendIcon(),
                                    contentDescription = null,
                                    tint = MaterialTheme.dayOneColors.onHeightContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                                AutoSizeSingleLineText(
                                    text = styledHeightDeltaText,
                                    style = MaterialTheme.typography.labelSmall.tabularNumbers().copy(
                                        lineHeight = 1.35.em,
                                    ),
                                    color = MaterialTheme.dayOneColors.onHeightContainer,
                                    minFontSize = 9.5.sp,
                                    maxFontSize = 12.sp,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPeriodShareDialog) {
        SummaryShareDialog(
            title = "Σύνοψη μήνα",
            shareSubject = "Μέρα Πρώτη • ${uiState.monthYearLabel}",
            summaryText = uiState.periodShareSummaryText,
            boldLineCount = 2,
            singleLineIndices = setOf(1),
            compactShareText = uiState.periodCompactChatShareSummaryText,
            imageSharePayload = SummarySharePayload.Month(
                input = uiState.periodShareSummaryInput,
                yearMonth = uiState.displayedMonth,
            ),
            onDismiss = { showPeriodShareDialog = false },
        )
    }
}

@Composable
private fun SummaryStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.primary,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val styledValue = remember(value) {
                styleLeadingMetric(
                    text = value,
                    valueWeight = FontWeight.Bold,
                    unitWeight = FontWeight.Medium,
                )
            }
            AutoSizeSingleLineText(
                text = styledValue,
                style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                color = valueColor,
                textAlign = TextAlign.Center,
                minFontSize = 10.sp,
                maxFontSize = 16.sp,
                stepSize = 0.5.sp,
                modifier = Modifier.fillMaxWidth(),
            )
            AutoSizeSingleLineText(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                minFontSize = 10.sp,
                maxFontSize = 11.5.sp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
