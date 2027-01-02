package com.dayone.app.ui.calendar

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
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
import com.dayone.app.ui.theme.DayOneBannerStyle
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.resolveDayOneInfoBannerStyle
import com.dayone.app.ui.theme.styleLeadingMetric
import com.dayone.app.ui.theme.tabularNumbers

internal const val MONTHLY_SUMMARY_WEIGHT_TAG = "monthly_summary_weight"
internal const val MONTHLY_SUMMARY_HEIGHT_TAG = "monthly_summary_height"

/**
 * Resolves the neutral/navy-slate surface, border, and contrast tokens shared by the
 * weight and height summary cards inside [MonthlySummaryCard], matching DayEntry info banners.
 */
internal fun resolveMonthlyMeasurementCardStyle(isDarkTheme: Boolean): DayOneBannerStyle =
    resolveDayOneInfoBannerStyle(isDarkTheme)

/**
 * Displays monthly KPI cards (with «Ηλικία σήμερα» placed first on the left strictly in the
 * current month, replacing «Ημέρες»), latest weight & height cards on unified neutral/navy-slate
 * surfaces, and a share trigger opening [SummaryShareDialog] with the monthly header
 * (`boldLineCount = 2`).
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
                val latestDelta = uiState.latestWeightDelta
                val weightIconTint = if (latestDelta != null && latestDelta.primaryDeltaGrams < 0) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.dayOneColors.weight
                }
                MonthlyMeasurementSummaryCard(
                    isDarkTheme = isDarkTheme,
                    subtitle = uiState.latestWeightSubtitle,
                    styledValue = uiState.latestWeightStyledText,
                    deltaIcon = latestDelta?.trendIcon(),
                    deltaIconTint = weightIconTint,
                    styledDeltaText = uiState.latestWeightDeltaStyledText,
                    modifier = Modifier.testTag(MONTHLY_SUMMARY_WEIGHT_TAG),
                )
            }

            val latestHeight = uiState.latestDisplayHeight
            if (latestHeight != null) {
                val latestHeightDelta = uiState.latestHeightDelta
                val heightIconTint = if (latestHeightDelta != null && latestHeightDelta.primaryDeltaMm < 0) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.dayOneColors.height
                }
                MonthlyMeasurementSummaryCard(
                    isDarkTheme = isDarkTheme,
                    subtitle = uiState.latestHeightSubtitle,
                    styledValue = uiState.latestHeightStyledText,
                    deltaIcon = latestHeightDelta?.trendIcon(),
                    deltaIconTint = heightIconTint,
                    styledDeltaText = uiState.latestHeightDeltaStyledText,
                    modifier = Modifier.testTag(MONTHLY_SUMMARY_HEIGHT_TAG),
                )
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
private fun MonthlyMeasurementSummaryCard(
    isDarkTheme: Boolean,
    subtitle: String?,
    styledValue: AnnotatedString?,
    deltaIcon: ImageVector?,
    deltaIconTint: Color,
    styledDeltaText: AnnotatedString?,
    modifier: Modifier = Modifier,
) {
    val style = resolveMonthlyMeasurementCardStyle(isDarkTheme)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.containerColor,
        border = BorderStroke(1.dp, style.borderColor),
        modifier = modifier.fillMaxWidth(),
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
                subtitle?.let { text ->
                    AutoSizeSingleLineText(
                        text = text,
                        style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                            fontWeight = FontWeight.Normal,
                            lineHeight = 1.35.em,
                            letterSpacing = (-0.1).sp,
                        ),
                        color = style.contentColor.copy(alpha = 0.85f),
                        minFontSize = 10.sp,
                        maxFontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                styledValue?.let { value ->
                    AutoSizeSingleLineText(
                        text = value,
                        style = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                            lineHeight = 1.35.em,
                        ),
                        color = style.contentColor,
                        minFontSize = 13.sp,
                        maxFontSize = 16.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (deltaIcon != null && styledDeltaText != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = deltaIcon,
                        contentDescription = null,
                        tint = deltaIconTint,
                        modifier = Modifier.size(14.dp),
                    )
                    AutoSizeSingleLineText(
                        text = styledDeltaText,
                        style = MaterialTheme.typography.labelSmall.tabularNumbers().copy(
                            lineHeight = 1.35.em,
                        ),
                        color = style.contentColor,
                        minFontSize = 9.5.sp,
                        maxFontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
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
