package com.dayone.app.ui.timeseries

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.ui.theme.DayOneMotion
import com.dayone.app.ui.theme.TABULAR_NUMBERS_FEATURE
import com.dayone.app.ui.theme.dayOneColors
import com.dayone.app.ui.theme.performChartScrubTick
import com.dayone.app.ui.util.GreekFormatters
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Interactive Compose [Canvas] line chart supporting tap and horizontal-drag point scrubbing with
 * Greek axis formatting and tabular numerals.
 */
@Composable
fun TimeSeriesChartCanvas(
    points: List<TimeSeriesPoint>,
    metric: TimeSeriesMetric,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 240.dp,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelectIndex by rememberUpdatedState(onSelectIndex)

    val primaryColor by animateColorAsState(
        targetValue = MaterialTheme.dayOneColors.forMetric(metric),
        animationSpec = DayOneMotion.mediumTween(),
        label = "chart_metric_color",
    )
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val cursorColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    val surfaceColor = MaterialTheme.colorScheme.surface

    val hasValidSelection = selectedIndex != null && selectedIndex in points.indices
    val targetFraction = if (!hasValidSelection || points.size <= 1) {
        0.5f
    } else {
        selectedIndex / (points.size - 1).toFloat()
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = DayOneMotion.fastTween(),
        label = "chart_cursor_fraction",
    )
    val animatedSelectionAlpha by animateFloatAsState(
        targetValue = if (hasValidSelection) 1f else 0f,
        animationSpec = DayOneMotion.fastTween(),
        label = "chart_cursor_alpha",
    )
    val animatedCursorIndex = if (points.size <= 1) 0f else animatedFraction * (points.size - 1)

    val labelTextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        color = labelColor,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
    )

    val nonNullValues = points.mapNotNull { it.value }
    val (yMin, yMax) = computeYBounds(metric, nonNullValues)
    val gridSteps = 4
    val yTickLabels = (0..gridSteps).map { i ->
        val fraction = i / gridSteps.toFloat()
        formatYAxisTick(metric, yMin + (yMax - yMin) * fraction)
    }
    val measuredYLabels = yTickLabels.map { textMeasurer.measure(it, style = labelTextStyle) }
    val maxTickWidthPx = measuredYLabels.maxOfOrNull { it.size.width } ?: 0
    val maxYTickHeightPx = measuredYLabels.maxOfOrNull { it.size.height } ?: 0
    val sampleXLabelHeightPx = textMeasurer.measure("31/12", style = labelTextStyle).size.height
    val leftPadDp = with(density) {
        maxOf(48.dp, maxTickWidthPx.toDp() + 12.dp)
    }
    val topPadDp = with(density) {
        maxOf(16.dp, (maxYTickHeightPx / 2f).toDp() + 4.dp)
    }
    val bottomPadDp = with(density) {
        maxOf(28.dp, sampleXLabelHeightPx.toDp() + 10.dp)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight)
            .pointerInput(points, leftPadDp) {
                if (points.isEmpty()) return@pointerInput
                val leftPad = leftPadDp.toPx()
                val rightPad = 16.dp.toPx()
                detectTapGestures { offset ->
                    val idx = mapXToIndex(offset.x, size.width.toFloat(), leftPad, rightPad, points.size)
                    if (idx != currentSelectedIndex) {
                        haptic.performChartScrubTick()
                    }
                    currentOnSelectIndex(idx)
                }
            }
            .pointerInput(points, leftPadDp) {
                if (points.isEmpty()) return@pointerInput
                val leftPad = leftPadDp.toPx()
                val rightPad = 16.dp.toPx()
                var lastDragIndex: Int? = null
                detectHorizontalDragGestures(
                    onDragStart = { lastDragIndex = currentSelectedIndex },
                    onDragEnd = { lastDragIndex = null },
                    onDragCancel = { lastDragIndex = null },
                ) { change, _ ->
                    change.consume()
                    val idx = mapXToIndex(change.position.x, size.width.toFloat(), leftPad, rightPad, points.size)
                    if (idx != lastDragIndex) {
                        lastDragIndex = idx
                        haptic.performChartScrubTick()
                        currentOnSelectIndex(idx)
                    }
                }
            },
    ) {
        val leftPad = leftPadDp.toPx()
        val rightPad = 16.dp.toPx()
        val topPad = topPadDp.toPx()
        val bottomPad = bottomPadDp.toPx()

        val chartWidth = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartHeightPx = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        // 1. Horizontal Y-axis gridlines and labels (4 intervals -> 5 lines)
        for (i in 0..gridSteps) {
            val fraction = i / gridSteps.toFloat()
            val y = topPad + chartHeightPx * (1f - fraction)

            drawLine(
                color = gridColor,
                start = Offset(leftPad, y),
                end = Offset(leftPad + chartWidth, y),
                strokeWidth = 1.dp.toPx(),
            )

            val measured = measuredYLabels[i]
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    x = (leftPad - measured.size.width - 6.dp.toPx()).coerceAtLeast(0f),
                    y = (y - measured.size.height / 2f).coerceAtLeast(0f),
                ),
            )
        }

        if (points.isEmpty()) return@Canvas

        // Compute point coordinates
        val coords: List<Offset?> = points.mapIndexed { index, point ->
            val value = point.value ?: return@mapIndexed null
            val x = indexToX(index, points.size, leftPad, chartWidth)
            val y = valueToChartY(value, yMin, yMax, topPad, chartHeightPx)
            Offset(x, y)
        }

        // 2. X-axis date ticks (evenly spaced, guaranteed non-overlapping)
        val measuredXLabels = mutableMapOf<Int, TextLayoutResult>()
        fun measureXLabel(index: Int): TextLayoutResult =
            measuredXLabels.getOrPut(index) {
                val dateLabel = GreekFormatters.formatDayMonth(points[index].date)
                textMeasurer.measure(dateLabel, style = labelTextStyle)
            }

        val placedXLabels = selectNonOverlappingXAxisLabels(
            totalCount = points.size,
            leftPad = leftPad,
            chartWidth = chartWidth,
            canvasWidth = size.width,
            labelWidthAt = { idx -> measureXLabel(idx).size.width.toFloat() },
            minGapPx = 8.dp.toPx(),
        )
        placedXLabels.forEach { placed ->
            drawText(
                textLayoutResult = measureXLabel(placed.index),
                topLeft = Offset(placed.leftX, topPad + chartHeightPx + 6.dp.toPx()),
            )
        }

        // 3. Soft area fill under contiguous non-null runs
        val areaBrush = Brush.verticalGradient(
            colors = listOf(
                primaryColor.copy(alpha = 0.22f),
                primaryColor.copy(alpha = 0.02f),
            ),
            startY = topPad,
            endY = topPad + chartHeightPx,
        )
        var runStart = -1
        for (i in 0..coords.size) {
            val c = coords.getOrNull(i)
            if (c != null) {
                if (runStart < 0) runStart = i
            } else if (runStart >= 0) {
                val runEnd = i - 1
                if (runEnd > runStart) {
                    val fillPath = Path().apply {
                        val startOffset = coords[runStart]!!
                        moveTo(startOffset.x, topPad + chartHeightPx)
                        for (k in runStart..runEnd) {
                            val pt = coords[k]!!
                            lineTo(pt.x, pt.y)
                        }
                        val endOffset = coords[runEnd]!!
                        lineTo(endOffset.x, topPad + chartHeightPx)
                        close()
                    }
                    drawPath(path = fillPath, brush = areaBrush)
                }
                runStart = -1
            }
        }

        // 4. Connecting line segments (drawn only when >= 2 consecutive points exist)
        for (i in 0 until points.lastIndex) {
            val c1 = coords[i] ?: continue
            val c2 = coords[i + 1] ?: continue

            drawLine(
                color = primaryColor,
                start = c1,
                end = c2,
                strokeWidth = 2.6.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // 5. Selected day vertical (and horizontal Y-axis reference) guide lines
        if (animatedSelectionAlpha > 0.01f) {
            val selectedX = if (points.size <= 1) {
                leftPad + chartWidth / 2f
            } else {
                leftPad + animatedFraction * chartWidth
            }
            drawLine(
                color = cursorColor.copy(alpha = cursorColor.alpha * animatedSelectionAlpha),
                start = Offset(selectedX, topPad),
                end = Offset(selectedX, topPad + chartHeightPx),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
            )
            val selectedCoord = if (hasValidSelection) coords.getOrNull(selectedIndex) else null
            if (selectedCoord != null) {
                drawLine(
                    color = cursorColor.copy(alpha = cursorColor.alpha * 0.7f * animatedSelectionAlpha),
                    start = Offset(leftPad, selectedCoord.y),
                    end = Offset(selectedCoord.x, selectedCoord.y),
                    strokeWidth = 1.25.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
                )
            }
        }

        // 6. Data point markers (solid dots for recorded values)
        val dotRadius = if (points.size > 20) 3.4.dp.toPx() else 4.5.dp.toPx()
        coords.forEachIndexed { index, center ->
            if (center == null) return@forEachIndexed
            val isSelectedDot = hasValidSelection && index == selectedIndex
            val proximity = if (hasValidSelection) {
                (1f - abs(index - animatedCursorIndex)).coerceIn(0f, 1f)
            } else {
                0f
            }

            if (proximity > 0.02f) {
                drawCircle(
                    color = primaryColor.copy(alpha = 0.24f * proximity),
                    radius = dotRadius * (1.35f + 0.95f * proximity),
                    center = center,
                )
            }

            if (isSelectedDot) {
                drawCircle(
                    color = surfaceColor,
                    radius = dotRadius * (1f + 0.28f * proximity) + 1.5.dp.toPx(),
                    center = center,
                )
            }

            drawCircle(
                color = primaryColor,
                radius = dotRadius * (1f + 0.28f * proximity),
                center = center,
            )
        }
    }
}

/**
 * Maps a point [index] within `0 until totalCount` to its horizontal canvas center coordinate.
 * A single-point series is centered inside the plot area.
 */
internal fun indexToX(
    index: Int,
    totalCount: Int,
    leftPad: Float,
    chartWidth: Float,
): Float {
    if (totalCount <= 1) return leftPad + chartWidth / 2f
    return leftPad + (index / (totalCount - 1).toFloat()) * chartWidth
}

/**
 * Linearly maps a measurement [value] into `[topPad, topPad + chartHeightPx]` using `[yMin, yMax]`
 * so markers align identically with the 5 horizontal Y-axis gridlines in both the live canvas
 * and exported PNG chart cards.
 */
internal fun valueToChartY(
    value: Float,
    yMin: Float,
    yMax: Float,
    topPad: Float,
    chartHeightPx: Float,
): Float {
    val normY = ((value - yMin) / (yMax - yMin).coerceAtLeast(1f)).coerceIn(0f, 1f)
    return topPad + chartHeightPx * (1f - normY)
}

internal data class PlacedXAxisLabel(
    val index: Int,
    val leftX: Float,
)

internal fun selectNonOverlappingXAxisLabels(
    totalCount: Int,
    leftPad: Float,
    chartWidth: Float,
    canvasWidth: Float,
    labelWidthAt: (Int) -> Float,
    minGapPx: Float,
    maxLabels: Int = 5,
): List<PlacedXAxisLabel> {
    if (totalCount <= 0) return emptyList()

    fun clampedLeft(index: Int, width: Float): Float {
        val centerX = indexToX(index, totalCount, leftPad, chartWidth)
        val minLeft = (leftPad - 10f).coerceAtLeast(0f)
        val maxLeft = (canvasWidth - width).coerceAtLeast(minLeft)
        return (centerX - width / 2f).coerceIn(minLeft, maxLeft)
    }

    if (totalCount == 1) {
        val w = labelWidthAt(0)
        return listOf(PlacedXAxisLabel(0, clampedLeft(0, w)))
    }

    val firstWidth = labelWidthAt(0)
    val firstLeft = clampedLeft(0, firstWidth)
    val firstRight = firstLeft + firstWidth

    val lastIndex = totalCount - 1
    val lastWidth = labelWidthAt(lastIndex)
    val lastLeft = clampedLeft(lastIndex, lastWidth)

    if (firstRight + minGapPx > lastLeft) {
        return listOf(PlacedXAxisLabel(0, firstLeft))
    }

    val targetIntervals = if (lastIndex == 6) {
        3
    } else {
        (maxLabels - 1).coerceAtLeast(1).coerceAtMost(lastIndex)
    }
    val candidateInteriorIndices = (1 until targetIntervals)
        .map { step -> ((step.toFloat() * lastIndex) / targetIntervals).roundToInt() }
        .distinct()
        .filter { it in 1 until lastIndex }

    val placed = mutableListOf(PlacedXAxisLabel(0, firstLeft))
    var prevRight = firstRight

    for (idx in candidateInteriorIndices) {
        val w = labelWidthAt(idx)
        val left = clampedLeft(idx, w)
        val right = left + w
        if (left >= prevRight + minGapPx && right + minGapPx <= lastLeft) {
            placed.add(PlacedXAxisLabel(idx, left))
            prevRight = right
        }
    }

    placed.add(PlacedXAxisLabel(lastIndex, lastLeft))
    return placed
}

/** Inverse of [indexToX] mapping a touch/drag [x] coordinate to the nearest point index. */
internal fun mapXToIndex(
    x: Float,
    totalWidth: Float,
    leftPad: Float,
    rightPad: Float,
    totalCount: Int,
): Int {
    if (totalCount <= 1) return 0
    val chartWidth = (totalWidth - leftPad - rightPad).coerceAtLeast(1f)
    val fraction = ((x - leftPad) / chartWidth).coerceIn(0f, 1f)
    return (fraction * (totalCount - 1)).roundToInt().coerceIn(0, totalCount - 1)
}

/**
 * Computes Y-axis `(min, max)` bounds spanning 4 equal intervals (5 gridlines):
 * - [TimeSeriesMetric.WEIGHT] aligns ticks to exact `50 g` multiples (zero rounding error).
 * - [TimeSeriesMetric.HEIGHT] aligns ticks to exact `10 mm` (`1 cm`) multiples.
 * - Count/volume metrics anchor at `0f`.
 */
internal fun computeYBounds(
    metric: TimeSeriesMetric,
    values: List<Float>,
): Pair<Float, Float> {
    if (values.isEmpty()) {
        return when (metric) {
            TimeSeriesMetric.WEIGHT -> 2500f to 4500f
            TimeSeriesMetric.HEIGHT -> 450f to 650f
            TimeSeriesMetric.SUPPLEMENT_ML -> 0f to 200f
            TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> 0f to 60f
            else -> 0f to 10f
        }
    }

    return when (metric) {
        TimeSeriesMetric.WEIGHT -> {
            val rawMin = values.min()
            val rawMax = values.max()
            val pad = if (rawMax == rawMin) {
                60f
            } else {
                (rawMax - rawMin).coerceAtLeast(200f) * 0.15f
            }
            val niceMin = (floor(((rawMin - pad) / 50f).toDouble()) * 50f).toFloat().coerceAtLeast(0f)
            val minStep = ceil(((rawMax + pad - niceMin) / 200f).toDouble()).toFloat().coerceAtLeast(1f) * 50f
            val niceMax = niceMin + minStep * 4f
            niceMin to niceMax
        }
        TimeSeriesMetric.HEIGHT -> {
            val rawMin = values.min()
            val rawMax = values.max()
            val span = (rawMax - rawMin).coerceAtLeast(40f)
            val pad = span * 0.2f
            val niceMin = (floor(((rawMin - pad) / 10f).toDouble()) * 10f).toFloat().coerceAtLeast(0f)
            val minStepMm = ceil(((rawMax + pad - niceMin) / 40f).toDouble()).toFloat().coerceAtLeast(1f) * 10f
            val niceMax = niceMin + minStepMm * 4f
            niceMin to niceMax
        }
        else -> {
            val rawMax = values.max()
            val step = when (metric) {
                TimeSeriesMetric.SUPPLEMENT_ML -> 40f
                TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> if (rawMax <= 20f) 4f else 20f
                else -> 4f
            }
            val niceMax = (ceil((rawMax.coerceAtLeast(step) / step).toDouble()) * step).toFloat()
            0f to niceMax
        }
    }
}

internal fun formatYAxisTick(metric: TimeSeriesMetric, value: Float): String = when (metric) {
    TimeSeriesMetric.WEIGHT -> "${value.roundToInt()}g"
    TimeSeriesMetric.HEIGHT -> HeightFormatter.formatHeight(value.roundToInt())
    TimeSeriesMetric.SUPPLEMENT_ML -> "${value.roundToInt()}"
    TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> "${value.roundToInt()}"
    else -> value.roundToInt().toString()
}
