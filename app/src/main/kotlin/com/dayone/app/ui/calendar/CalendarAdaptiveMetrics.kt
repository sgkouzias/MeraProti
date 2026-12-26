package com.dayone.app.ui.calendar

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.dayone.app.ui.theme.TABULAR_NUMBERS_FEATURE
import kotlin.math.roundToInt

/**
 * Coarse viewport classification governing monthly calendar scaling and spacing.
 */
internal enum class CalendarLayoutBucket {
    /** Phone portrait or narrow split-screen pane. */
    COMPACT_PORTRAIT,

    /** Phone or medium-width landscape viewport. */
    COMPACT_MEDIUM_LANDSCAPE,

    /** Tablet portrait or square expanded viewport (`min(width, height) >= 600.dp`). */
    EXPANDED_TABLET_PORTRAIT,

    /** Tablet landscape viewport (`min(width, height) >= 600.dp` and `width > height`). */
    EXPANDED_TABLET_LANDSCAPE,
}

/**
 * Breakpoint and clamping constants for [CalendarAdaptiveMetrics].
 */
internal object CalendarAdaptiveBounds {
    const val MIN_SCALE = 1.0f
    const val MAX_SCALE = 1.55f
    val COMPACT_PORTRAIT_BASELINE_MAX_WIDTH: Dp = 412.dp
    val LANDSCAPE_MIN_WIDTH: Dp = 560.dp
    val EXPANDED_MIN_SHORT_SIDE: Dp = 600.dp
    const val MIN_FONT_SCALE = 1.0f
    const val MAX_FONT_SCALE = 1.5f
    const val MAX_COMPACT_CELL_FONT_SCALE = 1.30f
    const val MAX_EXPANDED_CELL_FONT_SCALE = 1.40f
}

/**
 * Shared compact line-height trimming applied to calendar day numbers and breakdown counts.
 */
internal val CompactLineHeightStyle: LineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.Both,
)

/**
 * Resolves the [CalendarLayoutBucket] from the finite viewport dimensions available to the calendar.
 *
 * Negative dimensions are coerced to `0.dp` before classification.
 */
internal fun resolveCalendarLayoutBucket(
    availableWidth: Dp,
    availableHeight: Dp,
): CalendarLayoutBucket {
    val width = availableWidth.coerceAtLeast(0.dp)
    val height = availableHeight.coerceAtLeast(0.dp)
    val shortSide = minOf(width, height)
    val isLandscape = width > height
    return when {
        shortSide >= CalendarAdaptiveBounds.EXPANDED_MIN_SHORT_SIDE && isLandscape ->
            CalendarLayoutBucket.EXPANDED_TABLET_LANDSCAPE
        shortSide >= CalendarAdaptiveBounds.EXPANDED_MIN_SHORT_SIDE ->
            CalendarLayoutBucket.EXPANDED_TABLET_PORTRAIT
        width >= CalendarAdaptiveBounds.LANDSCAPE_MIN_WIDTH && isLandscape ->
            CalendarLayoutBucket.COMPACT_MEDIUM_LANDSCAPE
        else -> CalendarLayoutBucket.COMPACT_PORTRAIT
    }
}

/**
 * Computes a clamped scale factor within [CalendarAdaptiveBounds.MIN_SCALE]..[CalendarAdaptiveBounds.MAX_SCALE]
 * for the given [bucket] and [availableWidth].
 *
 * Standard portrait phones (`<= 412.dp`) keep an exact `1.0f` baseline for visual parity with v1.1.2.
 */
internal fun resolveCalendarScaleFactor(
    bucket: CalendarLayoutBucket,
    availableWidth: Dp,
): Float {
    val width = availableWidth.coerceAtLeast(0.dp)
    val raw = when (bucket) {
        CalendarLayoutBucket.COMPACT_PORTRAIT -> {
            if (width <= CalendarAdaptiveBounds.COMPACT_PORTRAIT_BASELINE_MAX_WIDTH) {
                CalendarAdaptiveBounds.MIN_SCALE
            } else {
                lerpFloat(
                    start = 1.0f,
                    stop = 1.12f,
                    fraction = widthFraction(
                        width = width,
                        start = CalendarAdaptiveBounds.COMPACT_PORTRAIT_BASELINE_MAX_WIDTH,
                        end = CalendarAdaptiveBounds.EXPANDED_MIN_SHORT_SIDE,
                    ),
                )
            }
        }
        CalendarLayoutBucket.COMPACT_MEDIUM_LANDSCAPE -> lerpFloat(
            start = 1.18f,
            stop = 1.30f,
            fraction = widthFraction(
                width = width,
                start = CalendarAdaptiveBounds.LANDSCAPE_MIN_WIDTH,
                end = 880.dp,
            ),
        )
        CalendarLayoutBucket.EXPANDED_TABLET_PORTRAIT -> lerpFloat(
            start = 1.28f,
            stop = 1.42f,
            fraction = widthFraction(
                width = width,
                start = CalendarAdaptiveBounds.EXPANDED_MIN_SHORT_SIDE,
                end = 840.dp,
            ),
        )
        CalendarLayoutBucket.EXPANDED_TABLET_LANDSCAPE -> lerpFloat(
            start = 1.40f,
            stop = CalendarAdaptiveBounds.MAX_SCALE,
            fraction = widthFraction(
                width = width,
                start = 840.dp,
                end = 1200.dp,
            ),
        )
    }
    return raw.coerceIn(CalendarAdaptiveBounds.MIN_SCALE, CalendarAdaptiveBounds.MAX_SCALE)
}

/**
 * Immutable, precomputed dimensions, typography bounds, and [TextAutoSize] specs for the monthly
 * calendar screen, grid cells, feeding breakdown icons/counts, legend, and footer.
 *
 * Icons, numbers, and spacing are interpolated together from [scaleFactor] with explicit `min`/`max`
 * bounds so content remains balanced and readable across phones, landscape panes, and tablets.
 */
@Immutable
internal data class CalendarAdaptiveMetrics(
    val bucket: CalendarLayoutBucket,
    val scaleFactor: Float,
    // Screen container
    val screenHorizontalPadding: Dp,
    val screenSectionSpacing: Dp,
    // Grid & weekday header
    val minCellHeight: Dp,
    val maxCellFontScale: Float,
    val weekdayHeaderFontSize: TextUnit,
    val weekdayHeaderVerticalPadding: Dp,
    // Day cell chrome & spacing
    val dayCircleSize: Dp,
    val dayNumberFontSize: TextUnit,
    val dayNumberLineHeight: TextUnit,
    val dayOneBadgeSize: Dp,
    val dayOneBadgeIconSize: Dp,
    val statusDotSize: Dp,
    val selectionCheckIconSize: Dp,
    val cornerBadgeInset: Dp,
    val cellHorizontalPadding: Dp,
    val cellVerticalPadding: Dp,
    val cellSectionSpacing: Dp,
    val cellMetricSpacing: Dp,
    // Feedings primary, breakdown, metric & KPI lines
    val feedingsPrimaryMinFont: TextUnit,
    val feedingsPrimaryMaxFont: TextUnit,
    val breakdownIconSize: Dp,
    val breakdownNumberMinFont: TextUnit,
    val breakdownNumberMaxFont: TextUnit,
    val breakdownItemSpacing: Dp,
    val breakdownRowSpacing: Dp,
    val breakdownIconNumberGap: Dp,
    val metricMinFont: TextUnit,
    val metricMaxFont: TextUnit,
    val kpiMinFont: TextUnit,
    val kpiMaxFont: TextUnit,
    val ageDayMinFont: TextUnit,
    val ageDayMaxFont: TextUnit,
    // Legend
    val legendFeedingIconSize: Dp,
    val legendDayOneIconSize: Dp,
    val legendFontSize: TextUnit,
    val legendItemIconTextGap: Dp,
    val legendHorizontalSpacing: Dp,
    val legendVerticalSpacing: Dp,
    val legendHorizontalPadding: Dp,
    val legendVerticalPadding: Dp,
    // Footer bar
    val footerIconSize: Dp,
    val footerMaxFontSize: TextUnit,
) {
    /** Pre-built auto-size configuration for the primary feedings count line (e.g. `"8 θηλ."`). */
    val feedingsPrimaryAutoSize: TextAutoSize = TextAutoSize.StepBased(
        minFontSize = feedingsPrimaryMinFont,
        maxFontSize = feedingsPrimaryMaxFont,
        stepSize = 0.5.sp,
    )

    /** Pre-built auto-size configuration for compact feeding breakdown numbers. */
    val breakdownNumberAutoSize: TextAutoSize = TextAutoSize.StepBased(
        minFontSize = breakdownNumberMinFont,
        maxFontSize = breakdownNumberMaxFont,
        stepSize = 0.5.sp,
    )

    /** Pre-built auto-size configuration for supplement ml and weight cell lines. */
    val metricAutoSize: TextAutoSize = TextAutoSize.StepBased(
        minFontSize = metricMinFont,
        maxFontSize = metricMaxFont,
        stepSize = 0.5.sp,
    )

    /** Pre-built auto-size configuration for the compact `ml/θηλ.` KPI line. */
    val kpiAutoSize: TextAutoSize = TextAutoSize.StepBased(
        minFontSize = kpiMinFont,
        maxFontSize = kpiMaxFont,
        stepSize = 0.5.sp,
    )

    /** Pre-built auto-size configuration for the subtle cell day-of-life label (`ημ. 1`). */
    val ageDayAutoSize: TextAutoSize = TextAutoSize.StepBased(
        minFontSize = ageDayMinFont,
        maxFontSize = ageDayMaxFont,
        stepSize = 0.5.sp,
    )

    private val dayNumberBaseStyle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = dayNumberFontSize,
        lineHeight = dayNumberLineHeight,
        fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
        lineHeightStyle = CompactLineHeightStyle,
    )

    /** Emphasized style for selected, today, birth-date, or data-bearing day numbers. */
    val dayNumberBoldStyle: TextStyle = dayNumberBaseStyle.copy(fontWeight = FontWeight.Bold)

    /** Regular style for empty, unselected day numbers. */
    val dayNumberMediumStyle: TextStyle = dayNumberBaseStyle.copy(fontWeight = FontWeight.Medium)

    /** Pre-built compact style for the subtle cell day-of-life label (`ημ. 1`). */
    val ageDayTextStyle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = ageDayMaxFont,
        fontWeight = FontWeight.Medium,
        lineHeight = 1.06.em,
        letterSpacing = (-0.1).sp,
        fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
        lineHeightStyle = CompactLineHeightStyle,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

    /** Pre-built compact style for the primary feedings count line (e.g. `"8 θηλ."`). */
    val feedingsPrimaryTextStyle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = feedingsPrimaryMaxFont,
        fontWeight = FontWeight.Medium,
        lineHeight = 1.08.em,
        fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
        lineHeightStyle = CompactLineHeightStyle,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

    /** Pre-built compact style for feeding breakdown numbers next to icons. */
    val feedingsBreakdownTextStyle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = breakdownNumberMaxFont,
        fontWeight = FontWeight.Medium,
        lineHeight = 1.06.em,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
        lineHeightStyle = CompactLineHeightStyle,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

    /** Pre-built compact style for supplement ml, weight, and height cell lines. */
    val metricLineTextStyle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = metricMaxFont,
        lineHeight = 1.06.em,
        fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
        lineHeightStyle = CompactLineHeightStyle,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

    /** Pre-built compact style for the compact `ml/θηλ.` KPI line. */
    val kpiLineTextStyle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = kpiMaxFont,
        lineHeight = 1.06.em,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = TABULAR_NUMBERS_FEATURE,
        lineHeightStyle = CompactLineHeightStyle,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

    /**
     * Clamps system [fontScale] within [CalendarAdaptiveBounds.MIN_FONT_SCALE]..[maxCellFontScale]
     * for the dense 7-column calendar grid.
     */
    fun effectiveCellFontScale(fontScale: Float): Float =
        fontScale.coerceIn(CalendarAdaptiveBounds.MIN_FONT_SCALE, maxCellFontScale)

    /**
     * Computes the minimum row height for a given system [fontScale], scaling moderately with the
     * clamped cell font scale while letting content drive taller rows via `IntrinsicSize.Min`.
     */
    fun effectiveMinCellHeight(fontScale: Float): Dp {
        val clamped = effectiveCellFontScale(fontScale)
        return (minCellHeight.value * (1f + (clamped - 1f) * 0.45f)).dp
    }

    /**
     * Computes the day-number circle diameter so high [fontScale] values never clip day digits.
     */
    fun effectiveDayCircleSize(fontScale: Float): Dp {
        val clamped = effectiveCellFontScale(fontScale)
        return maxOf(dayCircleSize, (dayNumberFontSize.value * clamped * 1.32f + 2f).dp)
    }

    companion object {
        /** Baseline metrics matching compact portrait phones (`360.dp x 780.dp`). */
        val CompactPortraitDefault: CalendarAdaptiveMetrics =
            resolveCalendarAdaptiveMetrics(availableWidth = 360.dp, availableHeight = 780.dp)
    }
}

/**
 * Resolves [CalendarAdaptiveMetrics] from finite viewport dimensions by classifying the layout
 * bucket and linearly interpolating every metric within explicit `min`/`max` bounds.
 */
internal fun resolveCalendarAdaptiveMetrics(
    availableWidth: Dp,
    availableHeight: Dp,
): CalendarAdaptiveMetrics {
    val bucket = resolveCalendarLayoutBucket(
        availableWidth = availableWidth,
        availableHeight = availableHeight,
    )
    val scaleFactor = resolveCalendarScaleFactor(
        bucket = bucket,
        availableWidth = availableWidth,
    )
    val t = (
        (scaleFactor - CalendarAdaptiveBounds.MIN_SCALE) /
            (CalendarAdaptiveBounds.MAX_SCALE - CalendarAdaptiveBounds.MIN_SCALE)
        ).coerceIn(0f, 1f)

    val maxCellFontScale = when (bucket) {
        CalendarLayoutBucket.COMPACT_PORTRAIT,
        CalendarLayoutBucket.COMPACT_MEDIUM_LANDSCAPE,
        -> CalendarAdaptiveBounds.MAX_COMPACT_CELL_FONT_SCALE
        CalendarLayoutBucket.EXPANDED_TABLET_PORTRAIT,
        CalendarLayoutBucket.EXPANDED_TABLET_LANDSCAPE,
        -> CalendarAdaptiveBounds.MAX_EXPANDED_CELL_FONT_SCALE
    }

    return CalendarAdaptiveMetrics(
        bucket = bucket,
        scaleFactor = scaleFactor,
        // Screen container
        screenHorizontalPadding = lerpHalfDp(10.dp, 20.dp, t),
        screenSectionSpacing = lerpHalfDp(14.dp, 20.dp, t),
        // Grid & weekday header
        minCellHeight = lerpHalfDp(48.dp, 58.dp, t),
        maxCellFontScale = maxCellFontScale,
        weekdayHeaderFontSize = lerpHalfSp(12.sp, 15.sp, t),
        weekdayHeaderVerticalPadding = lerpHalfDp(9.dp, 12.dp, t),
        // Day cell chrome & spacing
        dayCircleSize = lerpHalfDp(22.dp, 30.dp, t),
        dayNumberFontSize = lerpHalfSp(12.sp, 16.sp, t),
        dayNumberLineHeight = lerpHalfSp(14.sp, 19.sp, t),
        dayOneBadgeSize = lerpHalfDp(14.dp, 20.dp, t),
        dayOneBadgeIconSize = lerpHalfDp(10.dp, 15.dp, t),
        statusDotSize = lerpHalfDp(5.dp, 7.dp, t),
        selectionCheckIconSize = lerpHalfDp(11.dp, 15.dp, t),
        cornerBadgeInset = lerpHalfDp(2.5.dp, 5.dp, t),
        cellHorizontalPadding = lerpHalfDp(1.5.dp, 5.dp, t),
        cellVerticalPadding = lerpHalfDp(2.5.dp, 4.5.dp, t),
        cellSectionSpacing = lerpHalfDp(0.5.dp, 1.5.dp, t),
        cellMetricSpacing = lerpHalfDp(0.5.dp, 1.5.dp, t),
        // Feedings primary, breakdown, metric & KPI lines
        feedingsPrimaryMinFont = lerpHalfSp(6.sp, 8.sp, t),
        feedingsPrimaryMaxFont = lerpHalfSp(11.sp, 15.5.sp, t),
        breakdownIconSize = lerpHalfDp(10.dp, 16.dp, t),
        breakdownNumberMinFont = lerpHalfSp(6.sp, 8.sp, t),
        breakdownNumberMaxFont = lerpHalfSp(8.5.sp, 13.sp, t),
        breakdownItemSpacing = lerpHalfDp(1.5.dp, 6.dp, t),
        breakdownRowSpacing = lerpHalfDp(0.5.dp, 1.5.dp, t),
        breakdownIconNumberGap = lerpHalfDp(0.5.dp, 2.5.dp, t),
        metricMinFont = lerpHalfSp(6.sp, 8.5.sp, t),
        metricMaxFont = lerpHalfSp(10.sp, 14.sp, t),
        kpiMinFont = lerpHalfSp(5.sp, 7.sp, t),
        kpiMaxFont = lerpHalfSp(9.sp, 12.5.sp, t),
        ageDayMinFont = lerpHalfSp(5.sp, 7.sp, t),
        ageDayMaxFont = lerpHalfSp(8.sp, 10.5.sp, t),
        // Legend
        legendFeedingIconSize = lerpHalfDp(12.dp, 18.dp, t),
        legendDayOneIconSize = lerpHalfDp(13.dp, 19.dp, t),
        legendFontSize = lerpHalfSp(11.sp, 14.sp, t),
        legendItemIconTextGap = lerpHalfDp(4.dp, 6.dp, t),
        legendHorizontalSpacing = lerpHalfDp(12.dp, 20.dp, t),
        legendVerticalSpacing = lerpHalfDp(5.dp, 8.dp, t),
        legendHorizontalPadding = lerpHalfDp(12.dp, 18.dp, t),
        legendVerticalPadding = lerpHalfDp(7.dp, 10.5.dp, t),
        // Footer bar
        footerIconSize = lerpHalfDp(15.dp, 18.5.dp, t),
        footerMaxFontSize = lerpHalfSp(11.sp, 14.sp, t),
    )
}

private fun widthFraction(width: Dp, start: Dp, end: Dp): Float {
    val span = (end.value - start.value).coerceAtLeast(1f)
    return ((width.value - start.value) / span).coerceIn(0f, 1f)
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction.coerceIn(0f, 1f)

private fun lerpHalfDp(min: Dp, max: Dp, fraction: Float): Dp {
    val raw = lerpFloat(min.value, max.value, fraction)
    val rounded = (raw * 2f).roundToInt() / 2f
    return rounded.coerceIn(min.value, max.value).dp
}

private fun lerpHalfSp(min: TextUnit, max: TextUnit, fraction: Float): TextUnit {
    val raw = lerpFloat(min.value, max.value, fraction)
    val rounded = (raw * 2f).roundToInt() / 2f
    return rounded.coerceIn(min.value, max.value).sp
}
