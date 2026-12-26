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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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

/**
 * Detail card displaying the currently scrubbed [TimeSeriesPoint] with a shortcut to edit that day.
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
    val pointAgeLabel = BabyAgeFormatter.formatSummaryAge(babyBirthDate, point.date)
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val formattedPointValue = formatPointValue(metric, point.value)
                AnimatedContent(
                    targetState = point.date to formattedPointValue,
                    transitionSpec = {
                        fadeIn(DayOneMotion.fastTween()) togetherWith fadeOut(DayOneMotion.exitTween())
                    },
                    label = "selected_point_readout",
                    modifier = Modifier.weight(1f),
                ) { (displayDate, displayFormattedValue) ->
                    val styledPointValue = if (metric == TimeSeriesMetric.WEIGHT && point.value != null) {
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
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        AutoSizeSingleLineText(
                            text = if (pointAgeLabel != null) {
                                "${GreekFormatters.formatFullDate(displayDate)} • $pointAgeLabel"
                            } else {
                                GreekFormatters.formatFullDate(displayDate)
                            },
                            style = MaterialTheme.typography.titleMedium.tabularNumbers().copy(
                                fontSize = 15.sp,
                                lineHeight = 1.38.em,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            minFontSize = 10.5.sp,
                            maxFontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AutoSizeSingleLineText(
                            text = styledPointValue,
                            style = MaterialTheme.typography.headlineMedium.tabularNumbers().copy(
                                fontSize = 21.sp,
                                lineHeight = 1.33.em,
                            ),
                            color = metricColor,
                            minFontSize = 12.sp,
                            maxFontSize = 21.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (!isFuturePoint) {
                    OutlinedButton(
                        onClick = { onOpenDayEntry(point.date) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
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

            AnimatedVisibility(
                visible = metric == TimeSeriesMetric.WEIGHT && point.value != null,
                enter = fadeIn(DayOneMotion.fastTween()) + expandVertically(DayOneMotion.fastTween()),
                exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.dayOneColors.weightContainer,
                ) {
                    Text(
                        text = "Καταγεγραμμένη ζύγιση",
                        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                        color = MaterialTheme.dayOneColors.onWeightContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = metric == TimeSeriesMetric.HEIGHT && point.value != null,
                enter = fadeIn(DayOneMotion.fastTween()) + expandVertically(DayOneMotion.fastTween()),
                exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.dayOneColors.heightContainer,
                ) {
                    Text(
                        text = "Καταγεγραμμένη μέτρηση ύψους",
                        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                        color = MaterialTheme.dayOneColors.onHeightContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun PeriodSummaryRow(
    metric: TimeSeriesMetric,
    stats: MetricSummaryStats,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatBox(
            label = "Ελάχιστο",
            value = formatStatValue(metric, stats.minValue),
            modifier = Modifier.weight(1f),
        )
        StatBox(
            label = "Μέσος όρος",
            value = formatStatValue(metric, stats.averageValue),
            modifier = Modifier.weight(1f),
        )
        StatBox(
            label = "Μέγιστο",
            value = formatStatValue(metric, stats.maxValue),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            0.75.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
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
                        lineHeight = 1.35.em,
                        letterSpacing = (-0.15).sp,
                    ),
                    textAlign = TextAlign.Center,
                    minFontSize = 9.5.sp,
                    maxFontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            AutoSizeSingleLineText(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                minFontSize = 9.5.sp,
                maxFontSize = 11.sp,
                modifier = Modifier.fillMaxWidth(),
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
