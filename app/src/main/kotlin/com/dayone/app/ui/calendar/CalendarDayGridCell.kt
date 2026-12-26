package com.dayone.app.ui.calendar

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.R
import com.dayone.app.domain.formatter.BabyAgeFormatter
import com.dayone.app.domain.formatter.FeedingBreakdownFormatter
import com.dayone.app.domain.formatter.SupplementKpiFormatter
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.FeedingBreakdownItem
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.ResolvedDaySummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.DayOneTheme
import com.dayone.app.ui.theme.GreekLineHeightStyle
import com.dayone.app.ui.theme.NavyDeep
import com.dayone.app.ui.theme.NightSunContainer
import com.dayone.app.ui.theme.SunAmber
import com.dayone.app.ui.theme.SunBright
import com.dayone.app.ui.theme.SunContainer
import com.dayone.app.ui.theme.SunGold
import com.dayone.app.ui.theme.SunOnContainer
import com.dayone.app.ui.theme.TABULAR_NUMBERS_FEATURE
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.styleLeadingMetric
import com.dayone.app.ui.util.GreekFormatters
import java.time.LocalDate

private val FeedingsPrimaryTextStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    lineHeight = 1.25.em,
    fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
    lineHeightStyle = GreekLineHeightStyle,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

private val FeedingsBreakdownTextStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    lineHeight = 1.25.em,
    letterSpacing = (-0.2).sp,
    fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
    lineHeightStyle = CompactLineHeightStyle,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

@DrawableRes
internal fun feedingTypeIconRes(type: FeedingType): Int = when (type) {
    FeedingType.BREAST -> R.drawable.ic_feeding_breast
    FeedingType.SUPPLEMENT -> R.drawable.ic_feeding_supplement
    FeedingType.MIXED -> R.drawable.ic_feeding_mixed
}

private val MetricLineBaseStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    lineHeight = 1.15.em,
    fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
    lineHeightStyle = CompactLineHeightStyle,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

private val AgeDayTextStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    lineHeight = 1.15.em,
    letterSpacing = (-0.1).sp,
    fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
    lineHeightStyle = CompactLineHeightStyle,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

private val MetricLineCompactStyle = MetricLineBaseStyle.copy(letterSpacing = (-0.2).sp)

/**
 * Pre-formatted and pre-styled display content for a single [CalendarDayGridCell].
 */
@Immutable
data class CalendarCellDisplayContent(
    val showDayOneBadge: Boolean = false,
    val ageDayLabel: String? = null,
    val feedingsLabel: String? = null,
    val feedingsBreakdownItems: List<FeedingBreakdownItem> = emptyList(),
    val supplementLabel: String? = null,
    val supplementPerFeedingLabel: String? = null,
    val weightLabel: String? = null,
    val heightLabel: String? = null,
    val accessibilityDescription: String? = null,
    val styledSupplement: AnnotatedString? = supplementLabel?.let {
        styleLeadingMetric(text = it, valueWeight = FontWeight.Bold, unitWeight = FontWeight.Normal)
    },
    val styledSupplementPerFeeding: AnnotatedString? = supplementPerFeedingLabel?.let {
        styleLeadingMetric(text = it, valueWeight = FontWeight.SemiBold, unitWeight = FontWeight.Normal)
    },
    val styledWeight: AnnotatedString? = weightLabel?.let {
        styleLeadingMetric(text = it, valueWeight = FontWeight.Bold, unitWeight = FontWeight.Normal)
    },
    val styledHeight: AnnotatedString? = heightLabel?.let {
        styleLeadingMetric(text = it, valueWeight = FontWeight.Bold, unitWeight = FontWeight.Normal)
    },
    val visibleIndicatorCount: Int = (if (feedingsLabel != null) 1 else 0) +
        (if (feedingsBreakdownItems.isNotEmpty()) 1 else 0) +
        (if (supplementLabel != null) 1 else 0) +
        (if (supplementPerFeedingLabel != null) 1 else 0) +
        (if (weightLabel != null) 1 else 0) +
        (if (heightLabel != null) 1 else 0),
)

internal fun buildCalendarCellContentDescription(
    date: LocalDate,
    isDayOne: Boolean,
    summary: ResolvedDaySummary,
    ageDayLabel: String? = null,
): String {
    val parts = buildList {
        add(GreekFormatters.formatFullDate(date))
        if (isDayOne) {
            add("Ημέρα γέννησης")
        }
        if (ageDayLabel != null) {
            add("Ηλικία: $ageDayLabel")
        }
        if (summary.feedingCount > 0) {
            add(
                FeedingBreakdownFormatter.formatFullGreekSummary(
                    total = summary.feedingCount,
                    breakdown = summary.feedingBreakdown,
                ),
            )
        }
        if (summary.supplementMl > 0) {
            val kpi = summary.supplementPerFeedingMl?.takeIf { it > 0f }
            if (kpi != null) {
                add("Συμπλήρωμα: ${summary.supplementMl} ml (${SupplementKpiFormatter.formatCompact(kpi)})")
            } else {
                add("Συμπλήρωμα: ${summary.supplementMl} ml")
            }
        }
        summary.weightDisplay?.takeIf { it.isActual }?.let { weight ->
            add("Βάρος: ${GreekFormatters.formatWeightKgCompact(weight.grams)}")
        }
        summary.heightDisplay?.takeIf { it.isActual }?.let { height ->
            add("Ύψος: ${GreekFormatters.formatHeight(height.heightMm)}")
        }
    }
    return parts.joinToString(", ")
}

internal fun buildCalendarCellDisplayContent(cell: CalendarDayCell): CalendarCellDisplayContent =
    buildCalendarCellDisplayContent(
        isDayOne = cell.isDayOne,
        summary = cell.summary,
        birthDate = null,
    ).let { built ->
        if (cell.displayContent.ageDayLabel != null && built.ageDayLabel == null) {
            built.copy(ageDayLabel = cell.displayContent.ageDayLabel)
        } else {
            built
        }
    }

internal fun buildCalendarCellDisplayContent(
    isDayOne: Boolean,
    summary: ResolvedDaySummary?,
    birthDate: LocalDate? = null,
): CalendarCellDisplayContent {
    if (summary == null) return CalendarCellDisplayContent()
    val ageDayLabel = BabyAgeFormatter.formatCalendarCellDayAge(birthDate, summary.date)
    return CalendarCellDisplayContent(
        showDayOneBadge = isDayOne,
        ageDayLabel = ageDayLabel,
        feedingsLabel = FeedingBreakdownFormatter.formatMonthCellPrimary(summary.feedingCount),
        feedingsBreakdownItems = FeedingBreakdownFormatter.buildMonthCellBreakdownItems(
            total = summary.feedingCount,
            breakdown = summary.feedingBreakdown,
        ),
        supplementLabel = summary.supplementMl.takeIf { it > 0 }?.let { "${it}ml" },
        supplementPerFeedingLabel = summary.supplementPerFeedingMl
            ?.takeIf { it > 0f }
            ?.let(GreekFormatters::formatSupplementPerFeedingCalendarCell),
        weightLabel = summary.weightDisplay?.takeIf { it.isActual }?.let {
            GreekFormatters.formatWeightKgCompact(it.grams)
        },
        heightLabel = summary.heightDisplay?.takeIf { it.isActual }?.let {
            GreekFormatters.formatHeight(it.heightMm)
        },
        accessibilityDescription = buildCalendarCellContentDescription(
            date = summary.date,
            isDayOne = isDayOne,
            summary = summary,
            ageDayLabel = ageDayLabel,
        ),
    )
}

/**
 * Renders a single day (or lightweight padding) cell inside [ClassicMonthlyCalendarCard].
 *
 * Uses a fast-path for empty padding slots, allocates selection animations only when selection mode
 * is active or the cell is selected, and reads [pressedDateProvider] in `graphicsLayer` to avoid
 * recomposition during tap/navigation transitions.
 */
@Composable
internal fun CalendarDayGridCell(
    cell: CalendarDayCell,
    isDarkTheme: Boolean,
    isSelectionMode: Boolean,
    pressedDateProvider: () -> LocalDate?,
    showRightBorder: Boolean,
    showBottomBorder: Boolean,
    modifier: Modifier = Modifier,
    metrics: CalendarAdaptiveMetrics = CalendarAdaptiveMetrics.CompactPortraitDefault,
    highlightTodayPulse: Boolean = false,
    onTodayHighlightConsumed: () -> Unit = {},
) {
    val date = cell.date
    val summary = cell.summary
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)

    // Fast-path for empty padding cells: no animations, no effects, no text layout
    if (date == null || summary == null) {
        val paddingBackground = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f)
        Box(
            modifier = modifier
                .clipToBounds()
                .background(paddingBackground)
                .drawWithContent {
                    drawContent()
                    val strokeWidth = 0.65.dp.toPx()
                    if (showRightBorder) {
                        val x = size.width - strokeWidth / 2f
                        drawLine(
                            color = borderColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = strokeWidth,
                        )
                    }
                    if (showBottomBorder) {
                        val y = size.height - strokeWidth / 2f
                        drawLine(
                            color = borderColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = strokeWidth,
                        )
                    }
                },
        )
        return
    }

    val hasData = summary.hasAnyLoggedData
    val displayContent = cell.displayContent
    val selectedBorderColor = MaterialTheme.colorScheme.primary
    val dayOneBorderColor = if (isDarkTheme) SunGold else SunAmber
    val selectedFillColor = MaterialTheme.colorScheme.primary.copy(
        alpha = if (isDarkTheme) 0.22f else 0.14f,
    )

    val unselectedBackground = when {
        cell.isDayOne -> if (isDarkTheme) {
            NightSunContainer.copy(alpha = 0.78f)
        } else {
            SunContainer.copy(alpha = 0.62f)
        }
        cell.isToday -> MaterialTheme.colorScheme.primaryContainer.copy(
            alpha = if (isDarkTheme) 0.36f else 0.48f,
        )
        hasData -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(
            alpha = if (isDarkTheme) 0.48f else 0.38f,
        )
        cell.isWeekend -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
        else -> MaterialTheme.colorScheme.surface
    }

    // Only instantiate selection animation when selection mode is active or this cell is selected
    val selectionProgress = if (isSelectionMode || cell.isSelected) {
        animateFloatAsState(
            targetValue = if (cell.isSelected) 1f else 0f,
            animationSpec = DayOneMotion.mediumTween(),
            label = "cell_selection_progress",
        ).value
    } else {
        0f
    }

    val effectiveCellBackground = if (selectionProgress > 0f) {
        lerp(unselectedBackground, selectedFillColor, selectionProgress)
    } else {
        unselectedBackground
    }
    val dayCircleScale = 1f + 0.05f * selectionProgress

    // Only allocate the pulse Animatable and LaunchedEffect for the single "today" cell
    val todayPulseScaleValue = if (cell.isToday) {
        val todayPulseScale = remember { Animatable(1f) }
        LaunchedEffect(highlightTodayPulse) {
            if (highlightTodayPulse) {
                todayPulseScale.snapTo(1f)
                todayPulseScale.animateTo(1.14f, animationSpec = DayOneMotion.fastTween())
                todayPulseScale.animateTo(1f, animationSpec = DayOneMotion.fastTween())
                onTodayHighlightConsumed()
            }
        }
        todayPulseScale.value
    } else {
        1f
    }
    val effectiveDayCircleScale = dayCircleScale * todayPulseScaleValue

    val unselectedDayCircleBg = when {
        cell.isToday -> SunBright
        cell.isDayOne -> if (isDarkTheme) {
            SunGold.copy(alpha = 0.25f)
        } else {
            SunGold.copy(alpha = 0.45f)
        }
        else -> Color.Transparent
    }
    val effectiveDayCircleBg = if (selectionProgress > 0f) {
        lerp(unselectedDayCircleBg, MaterialTheme.colorScheme.primary, selectionProgress)
    } else {
        unselectedDayCircleBg
    }

    val unselectedDayNumberColor = when {
        cell.isToday -> NavyDeep
        cell.isDayOne -> if (isDarkTheme) SunBright else SunOnContainer
        cell.isFuture -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
        cell.isWeekend -> MaterialTheme.dayOneColors.feedings
        else -> MaterialTheme.colorScheme.onSurface
    }
    val effectiveDayNumberColor = if (selectionProgress > 0f) {
        lerp(unselectedDayNumberColor, MaterialTheme.colorScheme.onPrimary, selectionProgress)
    } else {
        unselectedDayNumberColor
    }

    val visibleIndicatorCount = displayContent.visibleIndicatorCount

    Box(
        modifier = modifier
            .clipToBounds()
            .background(effectiveCellBackground)
            .drawWithContent {
                drawContent()
                val strokeWidth = 0.65.dp.toPx()
                if (showRightBorder) {
                    val x = size.width - strokeWidth / 2f
                    drawLine(
                        color = borderColor,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = strokeWidth,
                    )
                }
                if (showBottomBorder) {
                    val y = size.height - strokeWidth / 2f
                    drawLine(
                        color = borderColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = strokeWidth,
                    )
                }
                if (cell.isDayOne && selectionProgress < 0.99f) {
                    val dayOneStroke = 1.6.dp.toPx()
                    val inset = dayOneStroke / 2f + 0.8.dp.toPx()
                    val corner = 6.dp.toPx()
                    drawRoundRect(
                        color = dayOneBorderColor.copy(alpha = 1f - selectionProgress),
                        topLeft = Offset(inset, inset),
                        size = Size(
                            width = (size.width - inset * 2f).coerceAtLeast(0f),
                            height = (size.height - inset * 2f).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius(corner, corner),
                        style = Stroke(width = dayOneStroke),
                    )
                }
                if (selectionProgress > 0.01f) {
                    val selectionStroke = 2.2.dp.toPx() * (0.7f + 0.3f * selectionProgress)
                    val inset = selectionStroke / 2f + 1.dp.toPx()
                    val corner = 8.dp.toPx()
                    drawRoundRect(
                        color = selectedBorderColor.copy(alpha = selectionProgress),
                        topLeft = Offset(inset, inset),
                        size = Size(
                            width = (size.width - inset * 2f).coerceAtLeast(0f),
                            height = (size.height - inset * 2f).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius(corner, corner),
                        style = Stroke(width = selectionStroke),
                    )
                }
            }
            .semantics {
                selected = cell.isSelected
                displayContent.accessibilityDescription?.let { description ->
                    contentDescription = description
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        if (displayContent.showDayOneBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = metrics.cornerBadgeInset, start = metrics.cornerBadgeInset)
                    .size(metrics.dayOneBadgeSize)
                    .clip(CircleShape)
                    .background(
                        if (isDarkTheme) {
                            SunGold.copy(alpha = 0.22f)
                        } else {
                            SunAmber.copy(alpha = 0.16f)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.WbSunny,
                    contentDescription = "Ημέρα γέννησης",
                    tint = if (isDarkTheme) SunBright else SunAmber,
                    modifier = Modifier.size(metrics.dayOneBadgeIconSize),
                )
            }
        }

        if (!cell.isSelected && (summary.hasBreastMilk || summary.urineCount > 0 || summary.stoolCount > 0)) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(
                        top = metrics.cornerBadgeInset + 1.5.dp,
                        end = metrics.cornerBadgeInset + 1.5.dp,
                    )
                    .size(metrics.statusDotSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.dayOneColors.weight),
            )
        }

        if (selectionProgress > 0.01f) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = metrics.cornerBadgeInset, end = metrics.cornerBadgeInset)
                    .graphicsLayer {
                        alpha = selectionProgress
                        val s = 0.72f + 0.28f * selectionProgress
                        scaleX = s
                        scaleY = s
                    }
                    .size(metrics.selectionCheckIconSize),
            )
        }

        val dayNumberStyle = if (cell.isSelected || cell.isToday || cell.isDayOne || hasData) {
            metrics.dayNumberBoldStyle
        } else {
            metrics.dayNumberMediumStyle
        }
        val dayCircleSize = metrics.effectiveDayCircleSize(LocalDensity.current.fontScale)
        val effectiveVerticalPadding = if (visibleIndicatorCount >= 6) {
            (metrics.cellVerticalPadding - 1.dp).coerceAtLeast(1.5.dp)
        } else {
            metrics.cellVerticalPadding
        }
        val effectiveMetricSpacing = if (visibleIndicatorCount >= 6) {
            (metrics.cellMetricSpacing - 0.5.dp).coerceAtLeast(0.5.dp)
        } else {
            metrics.cellMetricSpacing
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .graphicsLayer {
                    val isPressed = pressedDateProvider() == date
                    val scale = when {
                        isPressed -> 0.94f
                        selectionProgress > 0f -> 1f - 0.02f * selectionProgress
                        else -> 1f
                    }
                    scaleX = scale
                    scaleY = scale
                }
                .padding(
                    horizontal = metrics.cellHorizontalPadding,
                    vertical = effectiveVerticalPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(
                metrics.cellSectionSpacing,
                Alignment.CenterVertically,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(dayCircleSize)
                    .then(
                        if (cell.isToday || isSelectionMode || cell.isSelected) {
                            Modifier.graphicsLayer {
                                scaleX = effectiveDayCircleScale
                                scaleY = effectiveDayCircleScale
                            }
                        } else {
                            Modifier
                        },
                    )
                    .clip(CircleShape)
                    .background(effectiveDayCircleBg)
                    .then(
                        when {
                            cell.isSelected && cell.isToday -> Modifier.border(
                                width = 1.5.dp,
                                color = if (isDarkTheme) MaterialTheme.colorScheme.onPrimary else SunBright,
                                shape = CircleShape,
                            )
                            cell.isSelected && cell.isDayOne -> Modifier.border(
                                width = 1.5.dp,
                                color = SunGold,
                                shape = CircleShape,
                            )
                            cell.isToday -> Modifier.border(
                                width = 1.2.dp,
                                color = if (isDarkTheme) MaterialTheme.colorScheme.secondary else SunAmber,
                                shape = CircleShape,
                            )
                            cell.isDayOne -> Modifier.border(
                                width = 1.dp,
                                color = if (isDarkTheme) SunGold else SunAmber,
                                shape = CircleShape,
                            )
                            else -> Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = dayNumberStyle,
                    color = effectiveDayNumberColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            displayContent.ageDayLabel?.let { ageDayLabel ->
                Text(
                    text = ageDayLabel,
                    style = AgeDayTextStyle,
                    color = when {
                        cell.isSelected -> MaterialTheme.colorScheme.primary
                        cell.isDayOne -> if (isDarkTheme) SunBright else SunAmber
                        cell.isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = metrics.ageDayAutoSize,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calendar_cell_age_$date"),
                )
            }

            if (visibleIndicatorCount > 0) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(
                        effectiveMetricSpacing,
                        Alignment.CenterVertically,
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    displayContent.feedingsLabel?.let { feedingsLabel ->
                        Text(
                            text = feedingsLabel,
                            style = FeedingsPrimaryTextStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = metrics.feedingsPrimaryAutoSize,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (displayContent.feedingsBreakdownItems.isNotEmpty()) {
                        CalendarFeedingsBreakdownRow(
                            date = date,
                            items = displayContent.feedingsBreakdownItems,
                            metrics = metrics,
                        )
                    }

                    displayContent.styledSupplement?.let { styledSupplement ->
                        CalendarMetricLine(
                            styledText = styledSupplement,
                            color = MaterialTheme.dayOneColors.supplement,
                            style = MetricLineBaseStyle,
                            autoSize = metrics.metricAutoSize,
                        )
                    }

                    displayContent.styledSupplementPerFeeding?.let { styledKpi ->
                        CalendarMetricLine(
                            styledText = styledKpi,
                            color = MaterialTheme.dayOneColors.supplementPerFeeding,
                            style = MetricLineCompactStyle,
                            autoSize = metrics.kpiAutoSize,
                        )
                    }

                    displayContent.styledWeight?.let { styledWeight ->
                        CalendarMetricLine(
                            styledText = styledWeight,
                            color = MaterialTheme.dayOneColors.weight,
                            style = MetricLineBaseStyle,
                            autoSize = metrics.metricAutoSize,
                        )
                    }

                    displayContent.styledHeight?.let { styledHeight ->
                        CalendarMetricLine(
                            styledText = styledHeight,
                            color = MaterialTheme.dayOneColors.height,
                            style = MetricLineBaseStyle,
                            autoSize = metrics.metricAutoSize,
                            modifier = Modifier.testTag("calendar_cell_height_$date"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarFeedingsBreakdownRow(
    date: LocalDate,
    items: List<FeedingBreakdownItem>,
    modifier: Modifier = Modifier,
    metrics: CalendarAdaptiveMetrics = CalendarAdaptiveMetrics.CompactPortraitDefault,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("calendar_cell_breakdown_$date"),
        horizontalArrangement = Arrangement.spacedBy(
            metrics.breakdownItemSpacing,
            Alignment.CenterHorizontally,
        ),
        verticalArrangement = Arrangement.spacedBy(
            metrics.breakdownRowSpacing,
            Alignment.CenterVertically,
        ),
    ) {
        items.forEach { item ->
            val typeKey = item.type.name.lowercase()
            Row(
                modifier = Modifier.testTag(
                    "calendar_cell_breakdown_item_${date}_$typeKey",
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.breakdownIconNumberGap),
            ) {
                Icon(
                    painter = painterResource(id = feedingTypeIconRes(item.type)),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier
                        .size(metrics.breakdownIconSize)
                        .testTag("calendar_cell_breakdown_icon_${date}_$typeKey"),
                )
                Text(
                    text = item.count.toString(),
                    style = FeedingsBreakdownTextStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = metrics.breakdownNumberAutoSize,
                )
            }
        }
    }
}

@Composable
private fun CalendarMetricLine(
    styledText: AnnotatedString,
    color: Color,
    style: TextStyle,
    autoSize: TextAutoSize,
    modifier: Modifier = Modifier,
) {
    Text(
        text = styledText,
        style = style,
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = autoSize,
        modifier = modifier.fillMaxWidth(),
    )
}

private fun previewCalendarDayCell(
    feedingBreakdown: FeedingBreakdown,
    supplementMl: Int,
    weightGrams: Float,
    heightMm: Int? = null,
): CalendarDayCell {
    val date = LocalDate.of(2026, 12, 18)
    val summary = ResolvedDaySummary(
        date = date,
        feedingCount = feedingBreakdown.total,
        mixedFeedingCount = feedingBreakdown.mixed,
        feedingBreakdown = feedingBreakdown,
        hasBreastMilk = feedingBreakdown.breastOnly > 0 || feedingBreakdown.mixed > 0,
        supplementMl = supplementMl,
        urineCount = 4,
        stoolCount = 2,
        weightDisplay = WeightDisplay(
            grams = weightGrams,
            isActual = true,
            measuredOnDate = date,
        ),
        heightDisplay = heightMm?.let {
            HeightDisplay(
                heightMm = it,
                isActual = true,
                measuredOnDate = date,
            )
        },
        hasAnyLoggedData = true,
    )
    return CalendarDayCell(
        date = date,
        isToday = true,
        summary = summary,
        displayContent = buildCalendarCellDisplayContent(
            isDayOne = false,
            summary = summary,
        ),
    )
}

@Preview(name = "Calendar cell - normal (3 types)", showBackground = true)
@Composable
private fun CalendarDayGridCellPreviewNormal() {
    DayOneTheme {
        CalendarDayGridCell(
            cell = previewCalendarDayCell(
                feedingBreakdown = FeedingBreakdown(breastOnly = 2, formulaOnly = 2, mixed = 4),
                supplementMl = 185,
                weightGrams = 3450f,
                heightMm = 520,
            ),
            isDarkTheme = false,
            isSelectionMode = false,
            pressedDateProvider = { null },
            showRightBorder = true,
            showBottomBorder = true,
            modifier = Modifier
                .width(50.dp)
                .height(136.dp),
        )
    }
}

@Preview(name = "Calendar cell - single type (breast only)", showBackground = true)
@Composable
private fun CalendarDayGridCellPreviewSingleType() {
    DayOneTheme {
        CalendarDayGridCell(
            cell = previewCalendarDayCell(
                feedingBreakdown = FeedingBreakdown(breastOnly = 8, formulaOnly = 0, mixed = 0),
                supplementMl = 0,
                weightGrams = 3450f,
            ),
            isDarkTheme = false,
            isSelectionMode = false,
            pressedDateProvider = { null },
            showRightBorder = true,
            showBottomBorder = true,
            modifier = Modifier
                .width(50.dp)
                .height(136.dp),
        )
    }
}

@Preview(name = "Calendar cell - narrow worst case 12+12+12", showBackground = true)
@Composable
private fun CalendarDayGridCellPreviewNarrowWorstCase() {
    DayOneTheme {
        CalendarDayGridCell(
            cell = previewCalendarDayCell(
                feedingBreakdown = FeedingBreakdown(breastOnly = 12, formulaOnly = 12, mixed = 12),
                supplementMl = 310,
                weightGrams = 3540f,
                heightMm = 1050,
            ),
            isDarkTheme = false,
            isSelectionMode = false,
            pressedDateProvider = { null },
            showRightBorder = true,
            showBottomBorder = true,
            modifier = Modifier
                .width(42.dp)
                .height(136.dp),
        )
    }
}

@Preview(name = "Calendar cell - narrow worst case 12+12+12 large font", showBackground = true, fontScale = 1.35f)
@Composable
private fun CalendarDayGridCellPreviewNarrowWorstCaseLargeFont() {
    DayOneTheme {
        CalendarDayGridCell(
            cell = previewCalendarDayCell(
                feedingBreakdown = FeedingBreakdown(breastOnly = 12, formulaOnly = 12, mixed = 12),
                supplementMl = 310,
                weightGrams = 3540f,
                heightMm = 1050,
            ),
            isDarkTheme = false,
            isSelectionMode = false,
            pressedDateProvider = { null },
            showRightBorder = true,
            showBottomBorder = true,
            modifier = Modifier
                .width(42.dp)
                .height(184.dp),
        )
    }
}

@Preview(name = "Calendar cell - tablet landscape (3 types)", showBackground = true)
@Composable
private fun CalendarDayGridCellPreviewTabletLandscape() {
    val metrics = resolveCalendarAdaptiveMetrics(
        availableWidth = 1024.dp,
        availableHeight = 700.dp,
    )
    DayOneTheme {
        CalendarDayGridCell(
            cell = previewCalendarDayCell(
                feedingBreakdown = FeedingBreakdown(breastOnly = 12, formulaOnly = 12, mixed = 12),
                supplementMl = 310,
                weightGrams = 3540f,
                heightMm = 1050,
            ),
            isDarkTheme = false,
            isSelectionMode = false,
            pressedDateProvider = { null },
            showRightBorder = true,
            showBottomBorder = true,
            metrics = metrics,
            modifier = Modifier
                .width(140.dp)
                .height(metrics.effectiveCellHeight(1.0f)),
        )
    }
}
