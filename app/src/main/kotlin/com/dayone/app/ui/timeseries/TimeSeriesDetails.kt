package com.dayone.app.ui.timeseries

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.formatter.BabyAgeFormatter
import com.dayone.app.domain.formatter.GREEK_LOCALE
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.styleLeadingMetric
import com.dayone.app.ui.theme.styleWeightGramsAndKg
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters
import java.time.LocalDate
import kotlin.math.roundToInt

private data class SelectedPointReadoutKey(
    val date: LocalDate,
    val metric: TimeSeriesMetric,
    val value: Float?,
    val babyBirthDate: LocalDate?,
)

/**
 * Detail card displaying the currently scrubbed [TimeSeriesPoint] with a shortcut to edit that day.
 *
 * Uses a dedicated vertical hierarchy — full date → optional age/duration → value → responsive
 * badge & edit action `FlowRow` — so Greek age units (`εβδ.` / `ημ.`) never wrap awkwardly or
 * become orphaned beside the date or the «Επεξεργασία» button.
 */
@Composable
internal fun SelectedDayDetailCard(
    metric: TimeSeriesMetric,
    point: TimeSeriesPoint,
    onOpenDayEntry: (LocalDate) -> Unit,
    babyBirthDate: LocalDate? = null,
    today: LocalDate = LocalDate.now(),
) {
    val metricColor by animateColorAsState(
        targetValue = MaterialTheme.dayOneColors.forMetric(metric),
        animationSpec = DayOneMotion.mediumTween(),
        label = "detail_metric_color",
    )
    val isFuturePoint = point.date.isAfter(today)

    DayOneSectionCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .dayOneAnimateContentSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val readoutKey = SelectedPointReadoutKey(
                date = point.date,
                metric = metric,
                value = point.value,
                babyBirthDate = babyBirthDate,
            )
            AnimatedContent(
                targetState = readoutKey,
                transitionSpec = {
                    fadeIn(DayOneMotion.fastTween()) togetherWith fadeOut(DayOneMotion.exitTween())
                },
                label = "selected_point_readout",
                modifier = Modifier.fillMaxWidth(),
            ) { displayed ->
                val displayFormattedValue = formatPointValue(displayed.metric, displayed.value)
                val displayAgeLabel = BabyAgeFormatter.formatSummaryAge(
                    displayed.babyBirthDate,
                    displayed.date,
                )
                val styledPointValue = if (displayed.metric == TimeSeriesMetric.WEIGHT && displayed.value != null) {
                    styleWeightGramsAndKg(displayFormattedValue)
                } else {
                    styleLeadingMetric(
                        text = displayFormattedValue,
                        valueWeight = FontWeight.Bold,
                        unitWeight = FontWeight.Medium,
                        fallbackWeight = FontWeight.SemiBold,
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AutoSizeSingleLineText(
                        text = GreekFormatters.formatFullDate(displayed.date),
                        style = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                            fontSize = 16.sp,
                            lineHeight = 1.25.em,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        minFontSize = 10.sp,
                        maxFontSize = 16.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chart_selected_day_date"),
                    )
                    displayAgeLabel?.let { ageLabel ->
                        AutoSizeSingleLineText(
                            text = ageLabel,
                            style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                lineHeight = 1.25.em,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            minFontSize = 9.sp,
                            maxFontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chart_selected_day_age"),
                        )
                    }
                    AutoSizeSingleLineText(
                        text = styledPointValue,
                        style = MaterialTheme.typography.headlineMedium.tabularNumbers().copy(
                            fontSize = 21.sp,
                            lineHeight = 1.3.em,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = metricColor,
                        minFontSize = 10.sp,
                        maxFontSize = 21.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chart_selected_day_value"),
                    )
                }
            }

            val showWeightBadge = metric == TimeSeriesMetric.WEIGHT && point.value != null
            val showHeightBadge = metric == TimeSeriesMetric.HEIGHT && point.value != null
            if (showWeightBadge || showHeightBadge || !isFuturePoint) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    MeasurementBadgeChip(
                        visible = showWeightBadge,
                        text = "Καταγεγραμμένη ζύγιση",
                        containerColor = MaterialTheme.dayOneColors.weightContainer,
                        contentColor = MaterialTheme.dayOneColors.onWeightContainer,
                    )

                    MeasurementBadgeChip(
                        visible = showHeightBadge,
                        text = "Καταγεγραμμένη μέτρηση ύψους",
                        containerColor = MaterialTheme.dayOneColors.heightContainer,
                        contentColor = MaterialTheme.dayOneColors.onHeightContainer,
                    )

                    if (!isFuturePoint) {
                        OutlinedButton(
                            onClick = { onOpenDayEntry(point.date) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("chart_selected_day_edit_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Επεξεργασία",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MeasurementBadgeChip(
    visible: Boolean,
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(DayOneMotion.fastTween()) + expandVertically(DayOneMotion.fastTween()),
        exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = containerColor,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                color = contentColor,
                maxLines = 2,
                softWrap = true,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * Equal-height 3-column summary card row (`Ελάχιστο`, `Μέσος όρος`, `Μέγιστο`) using tabular
 * numerals and auto-sizing labels so values never clip in portrait, `fontScale 1.5f`, or landscape.
 */
@Composable
internal fun PeriodSummaryRow(
    metric: TimeSeriesMetric,
    stats: MetricSummaryStats,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StatBox(
            label = "Ελάχιστο",
            value = formatStatValue(metric, stats.minValue),
            cardTag = "chart_stat_min_card",
            valueTag = "chart_stat_min_value",
            labelTag = "chart_stat_min_label",
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
        StatBox(
            label = "Μέσος όρος",
            value = formatStatValue(metric, stats.averageValue),
            cardTag = "chart_stat_avg_card",
            valueTag = "chart_stat_avg_value",
            labelTag = "chart_stat_avg_label",
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
        StatBox(
            label = "Μέγιστο",
            value = formatStatValue(metric, stats.maxValue),
            cardTag = "chart_stat_max_card",
            valueTag = "chart_stat_max_value",
            labelTag = "chart_stat_max_label",
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
    }
}

@Composable
private fun StatBox(
    label: String,
    value: String,
    cardTag: String,
    valueTag: String,
    labelTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            0.75.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
        modifier = modifier
            .heightIn(min = 68.dp)
            .testTag(cardTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(vertical = 10.dp, horizontal = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            AnimatedContent(
                targetState = value,
                transitionSpec = {
                    fadeIn(DayOneMotion.fastTween()) togetherWith fadeOut(DayOneMotion.exitTween())
                },
                label = "stat_box_value",
                modifier = Modifier.fillMaxWidth(),
            ) { animatedValue ->
                AutoSizeSingleLineText(
                    text = styleLeadingMetric(
                        text = animatedValue,
                        valueWeight = FontWeight.Bold,
                        unitWeight = FontWeight.Normal,
                        fallbackWeight = FontWeight.Medium,
                    ),
                    style = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                        fontSize = 16.sp,
                        lineHeight = 1.28.em,
                        letterSpacing = (-0.15).sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    textAlign = TextAlign.Center,
                    minFontSize = 6.5.sp,
                    maxFontSize = 16.sp,
                    stepSize = 0.25.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(valueTag),
                )
            }
            AutoSizeSingleLineText(
                text = label,
                style = MaterialTheme.typography.labelSmall.tabularNumbers().copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    lineHeight = 1.28.em,
                    letterSpacing = (-0.1).sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                minFontSize = 7.sp,
                maxFontSize = 11.sp,
                stepSize = 0.25.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(labelTag),
            )
        }
    }
}

internal fun formatPointValue(metric: TimeSeriesMetric, value: Float?): String {
    if (value == null) {
        return if (metric == TimeSeriesMetric.SUPPLEMENT_PER_FEEDING) {
            "Χωρίς συμπλήρωμα"
        } else {
            "Χωρίς καταχώρηση"
        }
    }
    return when (metric) {
        TimeSeriesMetric.FEEDINGS -> {
            val count = value.roundToInt()
            if (count == 1) "1 θηλασμός" else "$count θηλασμοί"
        }
        TimeSeriesMetric.WEIGHT -> GreekFormatters.formatWeightGramsAndKg(value)
        TimeSeriesMetric.HEIGHT -> GreekFormatters.formatHeight(value.roundToInt())
        TimeSeriesMetric.SUPPLEMENT_ML -> "${value.roundToInt()} ml"
        TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> GreekFormatters.formatSupplementPerFeeding(value)
        TimeSeriesMetric.STOOL_COUNT -> {
            val count = value.roundToInt()
            if (count == 1) "1 κένωση" else "$count κενώσεις"
        }
        TimeSeriesMetric.URINE_COUNT -> {
            val count = value.roundToInt()
            if (count == 1) "1 ούρηση" else "$count ουρήσεις"
        }
    }
}

internal fun formatStatValue(metric: TimeSeriesMetric, value: Float?): String {
    if (value == null) return "—"
    return when (metric) {
        TimeSeriesMetric.WEIGHT -> GreekFormatters.formatWeightGramsCompact(value)
        TimeSeriesMetric.HEIGHT -> GreekFormatters.formatHeight(value.roundToInt())
        TimeSeriesMetric.SUPPLEMENT_ML -> "${value.roundToInt()} ml"
        TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> GreekFormatters.formatSupplementPerFeedingCompact(value)
        else -> String.format(GREEK_LOCALE, "%.1f", value)
    }
}
