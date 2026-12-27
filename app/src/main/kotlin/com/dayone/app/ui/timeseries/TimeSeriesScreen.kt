package com.dayone.app.ui.timeseries

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.formatter.BabyAgeFormatter
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.ui.components.AutoSizeSingleLineText
import com.dayone.app.ui.components.DayOneSectionCard
import com.dayone.app.ui.share.ChartShareInput
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.dayOneAnimateContentSize
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.performConfirm
import com.dayone.app.ui.theme.performSegmentSwitch
import com.dayone.app.ui.theme.tabularNumbers
import com.dayone.app.ui.util.GreekFormatters
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Interactive analytics screen for exploring feedings, supplement, KPI, weight, and diaper trends
 * across selectable date ranges (`7 ημ.`, `14 ημ.`, `30 ημ.`, `Μήνας`).
 */
@Composable
fun TimeSeriesScreen(
    uiState: TimeSeriesUiState,
    onBack: () -> Unit,
    onSelectMetric: (TimeSeriesMetric) -> Unit,
    onSelectRange: (TimeSeriesRange) -> Unit,
    onShiftMonth: (Long) -> Unit,
    onSelectPointIndex: (Int) -> Unit,
    onOpenDayEntry: (LocalDate) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showChartSharePreview by rememberSaveable { mutableStateOf(false) }
    var lastShareTapMs by remember { mutableLongStateOf(0L) }
    val headerText = remember(uiState.startDate, uiState.endDate, uiState.babyBirthDate) {
        buildChartHeaderText(
            startDate = uiState.startDate,
            endDate = uiState.endDate,
            babyBirthDate = uiState.babyBirthDate,
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = com.dayone.app.ui.theme.dayOneScaffoldWindowInsets(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(com.dayone.app.ui.theme.dayOneTopAppBarWindowInsets())
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chart_top_bar_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Πίσω",
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        AutoSizeSingleLineText(
                            text = "Γράφημα",
                            style = MaterialTheme.typography.titleLarge.copy(
                                lineHeight = 1.2.em,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            minFontSize = 16.sp,
                            maxFontSize = 20.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chart_top_bar_title"),
                        )
                        AutoSizeSingleLineText(
                            text = headerText.periodLabel,
                            style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                lineHeight = 1.25.em,
                                letterSpacing = (-0.1).sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            minFontSize = 8.sp,
                            maxFontSize = 12.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chart_top_bar_period"),
                        )
                        headerText.ageRangeLabel?.let { ageRangeLabel ->
                            AutoSizeSingleLineText(
                                text = ageRangeLabel,
                                style = MaterialTheme.typography.labelSmall.tabularNumbers().copy(
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 11.5.sp,
                                    lineHeight = 1.25.em,
                                    letterSpacing = (-0.1).sp,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                minFontSize = 7.sp,
                                maxFontSize = 11.5.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("chart_top_bar_age"),
                            )
                        }
                    }
                    IconButton(
                        enabled = !showChartSharePreview,
                        onClick = {
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastShareTapMs < 600L || showChartSharePreview) return@IconButton
                            lastShareTapMs = now
                            haptic.performConfirm()
                            showChartSharePreview = true
                        },
                        modifier = Modifier.testTag("chart_top_bar_share_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Κοινοποίηση γραφήματος",
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding(),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                ),
        ) {
            val configuration = LocalConfiguration.current
            val availableWidth = if (maxWidth != Dp.Infinity) maxWidth else configuration.screenWidthDp.dp
            val availableHeight = if (maxHeight != Dp.Infinity) maxHeight else configuration.screenHeightDp.dp
            val isWideLayout = availableWidth >= 720.dp
            val isMediumTablet = availableWidth >= 600.dp && availableWidth < 720.dp
            val horizontalPadding = if (isWideLayout || isMediumTablet) 24.dp else 16.dp
            val chartHeight = when {
                isWideLayout && availableHeight < 500.dp -> 200.dp
                isWideLayout || isMediumTablet -> 280.dp
                else -> 240.dp
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = 12.dp,
                        bottom = innerPadding.calculateBottomPadding() + 16.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Metrics Selector
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(TimeSeriesMetric.entries, key = { it.name }) { metric ->
                        FilterChip(
                            selected = uiState.selectedMetric == metric,
                            onClick = {
                                if (uiState.selectedMetric != metric) {
                                    haptic.performSegmentSwitch()
                                }
                                onSelectMetric(metric)
                            },
                            label = {
                                Text(
                                    text = GreekFormatters.metricLabel(metric),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 2.dp),
                                )
                            },
                        )
                    }
                }

                // Range Selector + Optional Month Shift
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(TimeSeriesRange.entries, key = { it.name }) { range ->
                        FilterChip(
                            selected = uiState.selectedRange == range,
                            onClick = {
                                if (uiState.selectedRange != range) {
                                    haptic.performSegmentSwitch()
                                }
                                onSelectRange(range)
                            },
                            label = {
                                Text(
                                    text = GreekFormatters.rangeLabel(range),
                                    style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 2.dp),
                                )
                            },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = uiState.selectedRange == TimeSeriesRange.SELECTED_MONTH,
                    enter = fadeIn(DayOneMotion.mediumTween()) + expandVertically(DayOneMotion.mediumTween()),
                    exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
                    modifier = Modifier.padding(horizontal = horizontalPadding),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            0.75.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                enabled = uiState.canShiftPreviousMonth,
                                onClick = {
                                    if (uiState.canShiftPreviousMonth) {
                                        onShiftMonth(-1)
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "Προηγούμενος μήνας",
                                )
                            }
                            AutoSizeSingleLineText(
                                text = GreekFormatters.formatMonthYear(uiState.referenceMonth),
                                style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                                minFontSize = 13.sp,
                                maxFontSize = 16.sp,
                            )
                            IconButton(onClick = { onShiftMonth(1) }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Επόμενος μήνας",
                                )
                            }
                        }
                    }
                }

                if (isWideLayout) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        TimeSeriesChartCard(
                            uiState = uiState,
                            chartHeight = chartHeight,
                            onSelectPointIndex = onSelectPointIndex,
                            modifier = Modifier.weight(1.25f),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            uiState.selectedPoint?.let { selectedPoint ->
                                SelectedDayDetailCard(
                                    metric = uiState.selectedMetric,
                                    point = selectedPoint,
                                    onOpenDayEntry = onOpenDayEntry,
                                    babyBirthDate = uiState.babyBirthDate,
                                    today = uiState.today,
                                )
                            }
                            PeriodSummaryRow(
                                metric = uiState.selectedMetric,
                                stats = uiState.summaryStats,
                            )
                        }
                    }
                } else {
                    Box(modifier = Modifier.padding(horizontal = horizontalPadding)) {
                        TimeSeriesChartCard(
                            uiState = uiState,
                            chartHeight = chartHeight,
                            onSelectPointIndex = onSelectPointIndex,
                        )
                    }

                    val selectedPoint = uiState.selectedPoint
                    if (selectedPoint != null) {
                        Box(modifier = Modifier.padding(horizontal = horizontalPadding)) {
                            SelectedDayDetailCard(
                                metric = uiState.selectedMetric,
                                point = selectedPoint,
                                onOpenDayEntry = onOpenDayEntry,
                                babyBirthDate = uiState.babyBirthDate,
                                today = uiState.today,
                            )
                        }
                    }

                    Box(modifier = Modifier.padding(horizontal = horizontalPadding)) {
                        PeriodSummaryRow(
                            metric = uiState.selectedMetric,
                            stats = uiState.summaryStats,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    if (showChartSharePreview) {
        val shareInput = remember(
            uiState.selectedMetric,
            uiState.selectedRange,
            uiState.referenceMonth,
            uiState.startDate,
            uiState.endDate,
            uiState.points,
            uiState.summaryStats,
            uiState.babyBirthDate,
        ) {
            ChartShareInput(
                metric = uiState.selectedMetric,
                range = uiState.selectedRange,
                referenceMonth = uiState.referenceMonth,
                startDate = uiState.startDate,
                endDate = uiState.endDate,
                points = uiState.points,
                summaryStats = uiState.summaryStats,
                babyBirthDate = uiState.babyBirthDate,
            )
        }
        ChartSharePreviewDialog(
            shareInput = shareInput,
            onDismiss = { showChartSharePreview = false },
            onShareError = { message ->
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            },
        )
    }
}

@Composable
private fun TimeSeriesChartCard(
    uiState: TimeSeriesUiState,
    chartHeight: Dp,
    onSelectPointIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    DayOneSectionCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .dayOneAnimateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = GreekFormatters.metricFullTitle(uiState.selectedMetric),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            )

            AnimatedVisibility(
                visible = uiState.selectedMetric == TimeSeriesMetric.WEIGHT,
                enter = fadeIn(DayOneMotion.fastTween()) + expandVertically(DayOneMotion.fastTween()),
                exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
            ) {
                MeasurementChartLegend(
                    color = MaterialTheme.dayOneColors.weight,
                    label = "Καταγεγραμμένες ζυγίσεις",
                )
            }

            AnimatedVisibility(
                visible = uiState.selectedMetric == TimeSeriesMetric.HEIGHT,
                enter = fadeIn(DayOneMotion.fastTween()) + expandVertically(DayOneMotion.fastTween()),
                exit = fadeOut(DayOneMotion.exitTween()) + shrinkVertically(DayOneMotion.exitTween()),
            ) {
                MeasurementChartLegend(
                    color = MaterialTheme.dayOneColors.height,
                    label = "Καταγεγραμμένες μετρήσεις ύψους",
                )
            }

            val isWeightOrHeight = uiState.selectedMetric == TimeSeriesMetric.WEIGHT ||
                uiState.selectedMetric == TimeSeriesMetric.HEIGHT
            val hasAnyMeasurementData = !isWeightOrHeight || uiState.points.any { it.value != null }

            if (!hasAnyMeasurementData) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (uiState.selectedMetric == TimeSeriesMetric.HEIGHT) {
                            "Δεν υπάρχουν καταγεγραμμένες μετρήσεις ύψους για αυτό το διάστημα."
                        } else {
                            "Δεν υπάρχουν καταγεγραμμένες ζυγίσεις για αυτό το διάστημα."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                TimeSeriesChartCanvas(
                    points = uiState.points,
                    metric = uiState.selectedMetric,
                    selectedIndex = uiState.selectedPointIndex,
                    onSelectIndex = onSelectPointIndex,
                    chartHeight = chartHeight,
                )
                if (uiState.selectedMetric == TimeSeriesMetric.SUPPLEMENT_PER_FEEDING &&
                    uiState.points.none { it.value != null }
                ) {
                    Text(
                        text = "Δεν υπάρχουν ημέρες με μη μηδενικό συμπλήρωμα ανά θηλασμό σε αυτό το διάστημα.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val helperText = when {
                    uiState.selectedMetric == TimeSeriesMetric.WEIGHT && uiState.points.size == 1 ->
                        "1 καταγεγραμμένη ζύγιση σε αυτό το διάστημα"
                    uiState.selectedMetric == TimeSeriesMetric.HEIGHT && uiState.points.size == 1 ->
                        "1 καταγεγραμμένη μέτρηση ύψους σε αυτό το διάστημα"
                    else ->
                        "Πατήστε ή σύρετε για λεπτομέρειες"
                }
                AutoSizeSingleLineText(
                    text = helperText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.sp,
                        lineHeight = 1.35.em,
                        letterSpacing = (-0.1).sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    minFontSize = 8.5.sp,
                    maxFontSize = 11.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Dedicated header lines rendered below the `"Γράφημα"` title in [TimeSeriesScreen]:
 * line 2 holds the date [periodLabel] (e.g. `21/12–27/12/2026`), and line 3 optionally holds
 * the baby [ageRangeLabel] (e.g. `2 εβδ. 4 ημ. – 3 εβδ. 3 ημ.`) so units never wrap awkwardly.
 */
internal data class ChartHeaderText(
    val periodLabel: String,
    val ageRangeLabel: String?,
)

/** Builds the separate period and age header lines for [TimeSeriesScreen]. */
internal fun buildChartHeaderText(
    startDate: LocalDate,
    endDate: LocalDate,
    babyBirthDate: LocalDate?,
): ChartHeaderText {
    val periodLabel = if (startDate.year != endDate.year) {
        "${GreekFormatters.formatShortDate(startDate)}–${GreekFormatters.formatShortDate(endDate)}"
    } else {
        "${GreekFormatters.formatDayMonth(startDate)}–${GreekFormatters.formatShortDate(endDate)}"
    }
    val ageRangeLabel = BabyAgeFormatter.formatPeriodAgeRange(
        birthDate = babyBirthDate,
        startDate = startDate,
        endDate = endDate,
    )
    return ChartHeaderText(
        periodLabel = periodLabel,
        ageRangeLabel = ageRangeLabel,
    )
}

@Composable
private fun MeasurementChartLegend(
    color: Color,
    label: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
