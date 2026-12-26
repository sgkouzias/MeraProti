package com.dayone.app.ui.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.dayone.app.domain.formatter.BabyAgeFormatter
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.ui.theme.CreamInk
import com.dayone.app.ui.theme.CreamMutedInk
import com.dayone.app.ui.theme.CreamOutlineVariant
import com.dayone.app.ui.theme.CreamSurface
import com.dayone.app.ui.theme.CreamSurfaceLow
import com.dayone.app.ui.theme.DayOneLightExtendedColors
import com.dayone.app.ui.theme.SunAmber
import com.dayone.app.ui.theme.SunContainer
import com.dayone.app.ui.theme.SunGold
import com.dayone.app.ui.theme.SunOnContainer
import com.dayone.app.ui.timeseries.MetricSummaryStats
import com.dayone.app.ui.timeseries.computeYBounds
import com.dayone.app.ui.timeseries.formatStatValue
import com.dayone.app.ui.timeseries.formatYAxisTick
import com.dayone.app.ui.timeseries.indexToX
import com.dayone.app.ui.timeseries.selectNonOverlappingXAxisLabels
import com.dayone.app.ui.util.GreekFormatters
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/** Input payload for exporting a time-series chart card as an offline PNG image. */
data class ChartShareInput(
    val metric: TimeSeriesMetric,
    val range: TimeSeriesRange,
    val referenceMonth: YearMonth,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val points: List<TimeSeriesPoint>,
    val summaryStats: MetricSummaryStats,
    val babyBirthDate: LocalDate? = null,
)

/** Pure-Kotlin presentation model rendered by [ChartShareCardRenderer] into an offline PNG card. */
data class ChartShareCardModel(
    val brandTitle: String = "Μέρα Πρώτη",
    val rangeBadgeLabel: String,
    val title: String,
    val dateRangeLabel: String,
    val subtitleNote: String,
    val minLabel: String,
    val averageLabel: String,
    val maxLabel: String,
    val hasPlotData: Boolean,
    val emptyStateMessage: String?,
)

/**
 * Builds and renders a high-contrast, light-palette Greek time-series chart card PNG completely
 * offline (independent of the user's dark theme), reusing the shared header logo loader and live
 * chart axis/stat helpers.
 */
object ChartShareCardRenderer {

    private const val OUTER_MARGIN = 44f
    private const val CARD_PADDING = 52f
    private const val CARD_CORNER_RADIUS = 40f
    private const val PLOT_CONTAINER_RADIUS = 26f
    private const val STAT_TILE_RADIUS = 22f
    private const val PLOT_CONTAINER_HEIGHT = 480f
    private const val PLOT_INNER_PAD_TOP = 34f
    private const val PLOT_INNER_PAD_RIGHT = 32f
    private const val PLOT_LEFT_GUTTER = 112f
    private const val PLOT_BOTTOM_GUTTER = 56f
    private const val STAT_GAP = 18f
    private const val STAT_TILE_HEIGHT = 128f
    private const val STAT_TILE_PAD_H = 16f
    private const val PURE_WHITE = 0xFFFFFFFF.toInt()

    /** Maps a [ChartShareInput] into display-ready Greek strings for the exported PNG chart card. */
    fun buildChartShareCardModel(input: ChartShareInput): ChartShareCardModel {
        val baseDateRangeLabel = when {
            input.range == TimeSeriesRange.SELECTED_MONTH ->
                "${GreekFormatters.formatMonthYear(input.referenceMonth)} " +
                    "(${GreekFormatters.formatDayMonth(input.startDate)} – ${GreekFormatters.formatShortDate(input.endDate)})"
            input.startDate.year != input.endDate.year ->
                "${GreekFormatters.formatShortDate(input.startDate)} – ${GreekFormatters.formatShortDate(input.endDate)}"
            else ->
                "${GreekFormatters.formatDayMonth(input.startDate)} – ${GreekFormatters.formatShortDate(input.endDate)}"
        }
        val periodAgeRange = BabyAgeFormatter.formatPeriodAgeRange(
            birthDate = input.babyBirthDate,
            startDate = input.startDate,
            endDate = input.endDate,
        )
        val dateRangeLabel = if (periodAgeRange != null) {
            "$baseDateRangeLabel • $periodAgeRange"
        } else {
            baseDateRangeLabel
        }

        val subtitleNote = when (input.metric) {
            TimeSeriesMetric.WEIGHT ->
                "Περιλαμβάνονται μόνο πραγματικές ζυγίσεις (χωρίς μεταφορά βάρους)"
            TimeSeriesMetric.HEIGHT ->
                "Περιλαμβάνονται μόνο πραγματικές μετρήσεις ύψους (χωρίς μεταφορά ύψους)"
            TimeSeriesMetric.SUPPLEMENT_PER_FEEDING ->
                "Υπολογίζεται μόνο για ημέρες με συμπλήρωμα > 0 ml"
            else -> when (val count = input.summaryStats.actualMeasurementsCount) {
                1 -> "Ημερήσια εξέλιξη • 1 ημέρα με καταγραφή"
                in 2..Int.MAX_VALUE -> "Ημερήσια εξέλιξη • $count ημέρες με καταγραφή"
                else -> "Ημερήσια εξέλιξη • χωρίς καταγραφές στο διάστημα"
            }
        }

        val hasPlotData = input.points.any { it.value != null }
        val emptyStateMessage = if (hasPlotData) {
            null
        } else {
            when (input.metric) {
                TimeSeriesMetric.WEIGHT ->
                    "Δεν υπάρχουν καταγεγραμμένες ζυγίσεις για αυτό το διάστημα."
                TimeSeriesMetric.HEIGHT ->
                    "Δεν υπάρχουν καταγεγραμμένες μετρήσεις ύψους για αυτό το διάστημα."
                TimeSeriesMetric.SUPPLEMENT_PER_FEEDING ->
                    "Δεν υπάρχουν ημέρες με μη μηδενικό συμπλήρωμα ανά θηλασμό σε αυτό το διάστημα."
                else ->
                    "Δεν υπάρχουν δεδομένα για αυτό το διάστημα."
            }
        }

        return ChartShareCardModel(
            rangeBadgeLabel = GreekFormatters.rangeLabel(input.range),
            title = GreekFormatters.metricFullTitle(input.metric),
            dateRangeLabel = dateRangeLabel,
            subtitleNote = subtitleNote,
            minLabel = formatStatValue(input.metric, input.summaryStats.minValue),
            averageLabel = formatStatValue(input.metric, input.summaryStats.averageValue),
            maxLabel = formatStatValue(input.metric, input.summaryStats.maxValue),
            hasPlotData = hasPlotData,
            emptyStateMessage = emptyStateMessage,
        )
    }

    /**
     * Renders [input] onto an `ARGB_8888` [Bitmap] using a fixed high-contrast light palette
     * (regardless of dark theme). Caller owns and should recycle the returned [Bitmap].
     */
    fun renderChartCardBitmap(
        context: Context,
        input: ChartShareInput,
        cardWidthPx: Int = DaySummaryCardRenderer.DEFAULT_CARD_WIDTH_PX,
    ): Bitmap {
        val model = buildChartShareCardModel(input)
        val width = cardWidthPx.coerceAtLeast(480)
        val logoSpec = SummaryCardLogoLoader.computeSubtleLogoSpec(width)
        val contentLeft = OUTER_MARGIN + CARD_PADDING
        val contentWidth = (width - 2f * contentLeft).roundToInt().coerceAtLeast(240)
        val metricColor = DayOneLightExtendedColors.forMetric(input.metric).toArgb()

        val regularTypeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val mediumTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val boldTypeface = Typeface.create("sans-serif", Typeface.BOLD)

        val brandMeraPaint = textPaint(28f, CreamMutedInk.copy(alpha = 0.90f).toArgb(), mediumTypeface)
        val brandProtiPaint = textPaint(28f, SunAmber.copy(alpha = 0.88f).toArgb(), boldTypeface)
        val pillTextPaint = textPaint(25f, SunOnContainer.toArgb(), mediumTypeface)

        val titlePaint = textPaint(40f, CreamInk.toArgb(), boldTypeface)
        val dateRangePaint = textPaint(27f, CreamInk.copy(alpha = 0.82f).toArgb(), mediumTypeface)
        val subtitleNotePaint = textPaint(24f, CreamMutedInk.toArgb(), regularTypeface)
        val emptyStatePaint = textPaint(26f, CreamMutedInk.toArgb(), mediumTypeface, Layout.Alignment.ALIGN_CENTER)

        val axisTickPaint = textPaint(21f, CreamMutedInk.toArgb(), mediumTypeface).apply {
            fontFeatureSettings = "tnum"
        }

        val statLabelPaint = textPaint(23f, CreamMutedInk.toArgb(), regularTypeface)

        val titleLayout = buildStaticLayout(model.title, titlePaint, contentWidth, 1.15f)
        val dateRangeLayout = buildStaticLayout(model.dateRangeLabel, dateRangePaint, contentWidth, 1.2f)
        val noteDotSpace = 22f
        val noteTextWidth = (contentWidth - noteDotSpace.roundToInt()).coerceAtLeast(160)
        val subtitleNoteLayout = buildStaticLayout(model.subtitleNote, subtitleNotePaint, noteTextWidth, 1.25f)

        val badgeDiameter = (logoSpec.sizePx + logoSpec.badgePaddingPx * 2).toFloat()
        val headerRowHeight = maxOf(badgeDiameter, 62f)
        val dividerGapTop = 26f
        val dividerGapBottom = 30f

        val measuredCardHeight = CARD_PADDING +
            headerRowHeight + dividerGapTop + dividerGapBottom +
            titleLayout.height + 10f +
            dateRangeLayout.height + 14f +
            subtitleNoteLayout.height + 30f +
            PLOT_CONTAINER_HEIGHT + 24f +
            STAT_TILE_HEIGHT +
            CARD_PADDING

        val totalHeight = (measuredCardHeight + OUTER_MARGIN * 2f).roundToInt().coerceAtLeast(760)
        val cardHeight = totalHeight - OUTER_MARGIN * 2f

        val bitmap = createBitmap(width, totalHeight)
        val canvas = Canvas(bitmap)
        val logoBitmap = SummaryCardLogoLoader.loadHeaderLogoBitmap(context, logoSpec.sizePx)

        try {
            // Fixed high-contrast light linen backdrop
            canvas.drawColor(CreamSurfaceLow.toArgb())

            val cardRect = RectF(
                OUTER_MARGIN,
                OUTER_MARGIN,
                width - OUTER_MARGIN,
                OUTER_MARGIN + cardHeight,
            )
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = CreamOutlineVariant.toArgb()
            }
            fillPaint.color = CreamSurface.toArgb()
            canvas.drawRoundRect(cardRect, CARD_CORNER_RADIUS, CARD_CORNER_RADIUS, fillPaint)
            canvas.drawRoundRect(cardRect, CARD_CORNER_RADIUS, CARD_CORNER_RADIUS, strokePaint)

            var y = OUTER_MARGIN + CARD_PADDING
            val headerCenterY = y + headerRowHeight / 2f

            // Subtle header badge + app logo
            val badgeRadius = badgeDiameter / 2f
            val badgeCenterX = contentLeft + badgeRadius
            fillPaint.color = SunContainer.copy(alpha = 0.65f).toArgb()
            canvas.drawCircle(badgeCenterX, headerCenterY, badgeRadius, fillPaint)
            strokePaint.strokeWidth = 1.5f
            strokePaint.color = SunGold.copy(alpha = 0.55f).toArgb()
            canvas.drawCircle(badgeCenterX, headerCenterY, badgeRadius, strokePaint)

            val logoRadius = logoSpec.sizePx / 2f
            if (logoBitmap != null) {
                val clipPath = Path().apply {
                    addCircle(badgeCenterX, headerCenterY, logoRadius, Path.Direction.CW)
                }
                val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = logoSpec.alpha
                }
                val destRect = Rect(
                    (badgeCenterX - logoRadius).roundToInt(),
                    (headerCenterY - logoRadius).roundToInt(),
                    (badgeCenterX + logoRadius).roundToInt(),
                    (headerCenterY + logoRadius).roundToInt(),
                )
                canvas.withClip(clipPath) {
                    drawBitmap(logoBitmap, null, destRect, logoPaint)
                }
            } else {
                DaySummaryCardRenderer.drawSunSymbol(
                    canvas = canvas,
                    centerX = badgeCenterX,
                    centerY = headerCenterY,
                    coreRadius = logoRadius * 0.42f,
                    rayInnerRadius = logoRadius * 0.58f,
                    rayOuterRadius = logoRadius * 0.80f,
                    color = SunAmber.copy(alpha = 0.82f).toArgb(),
                )
            }

            val brandX = contentLeft + badgeDiameter + 18f
            val brandBaseline = centeredBaseline(headerCenterY, brandMeraPaint)
            val meraPart = "Μέρα "
            canvas.drawText(meraPart, brandX, brandBaseline, brandMeraPaint)
            canvas.drawText("Πρώτη", brandX + brandMeraPaint.measureText(meraPart), brandBaseline, brandProtiPaint)

            // Right range pill with sun symbol
            val pillPaddingH = 22f
            val pillHeight = 52f
            val sunRadius = 8.5f
            val sunToTextGap = 14f
            val pillTextWidth = pillTextPaint.measureText(model.rangeBadgeLabel)
            val sunVisualWidth = (sunRadius + 6f) * 2f
            val pillWidth = pillPaddingH * 2f + sunVisualWidth + sunToTextGap + pillTextWidth
            val pillRect = RectF(
                contentLeft + contentWidth - pillWidth,
                headerCenterY - pillHeight / 2f,
                contentLeft + contentWidth,
                headerCenterY + pillHeight / 2f,
            )
            fillPaint.color = SunContainer.copy(alpha = 0.82f).toArgb()
            canvas.drawRoundRect(pillRect, pillHeight / 2f, pillHeight / 2f, fillPaint)

            DaySummaryCardRenderer.drawSunSymbol(
                canvas = canvas,
                centerX = pillRect.left + pillPaddingH + sunVisualWidth / 2f,
                centerY = headerCenterY,
                coreRadius = 6.2f,
                rayInnerRadius = 9.5f,
                rayOuterRadius = 13.0f,
                color = SunAmber.toArgb(),
            )
            canvas.drawText(
                model.rangeBadgeLabel,
                pillRect.left + pillPaddingH + sunVisualWidth + sunToTextGap,
                centeredBaseline(headerCenterY, pillTextPaint),
                pillTextPaint,
            )

            // Subtle divider
            y += headerRowHeight + dividerGapTop
            strokePaint.strokeWidth = 1.5f
            strokePaint.color = CreamOutlineVariant.toArgb()
            canvas.drawLine(contentLeft, y, contentLeft + contentWidth, y, strokePaint)
            y += dividerGapBottom

            // Title, date range & subtitle note
            drawStaticLayout(canvas, titleLayout, contentLeft, y)
            y += titleLayout.height + 10f
            drawStaticLayout(canvas, dateRangeLayout, contentLeft, y)
            y += dateRangeLayout.height + 14f

            val firstLineCenterY = y + lineHeight(subtitleNotePaint) / 2f
            fillPaint.color = metricColor
            canvas.drawCircle(contentLeft + 6f, firstLineCenterY, 6f, fillPaint)
            drawStaticLayout(canvas, subtitleNoteLayout, contentLeft + noteDotSpace, y)
            y += subtitleNoteLayout.height + 30f

            // High-contrast white plot container
            val plotRect = RectF(contentLeft, y, contentLeft + contentWidth, y + PLOT_CONTAINER_HEIGHT)
            fillPaint.color = PURE_WHITE
            canvas.drawRoundRect(plotRect, PLOT_CONTAINER_RADIUS, PLOT_CONTAINER_RADIUS, fillPaint)
            strokePaint.strokeWidth = 1.5f
            strokePaint.color = CreamOutlineVariant.toArgb()
            canvas.drawRoundRect(plotRect, PLOT_CONTAINER_RADIUS, PLOT_CONTAINER_RADIUS, strokePaint)

            if (!model.hasPlotData) {
                val emptyText = model.emptyStateMessage.orEmpty()
                val emptyWidth = (plotRect.width() - 96f).roundToInt().coerceAtLeast(160)
                val emptyLayout = buildStaticLayout(
                    text = emptyText,
                    paint = emptyStatePaint,
                    widthPx = emptyWidth,
                    lineSpacingMultiplier = 1.25f,
                    alignment = Layout.Alignment.ALIGN_CENTER,
                )
                val emptyX = plotRect.left + (plotRect.width() - emptyWidth) / 2f
                val emptyY = plotRect.top + (plotRect.height() - emptyLayout.height) / 2f
                drawStaticLayout(canvas, emptyLayout, emptyX, emptyY)
            } else {
                drawChartPlot(
                    canvas = canvas,
                    plotRect = plotRect,
                    input = input,
                    metricColor = metricColor,
                    axisTickPaint = axisTickPaint,
                )
            }
            y += PLOT_CONTAINER_HEIGHT + 24f

            // 3-column Min / Average / Max summary row
            val tileWidth = (contentWidth - STAT_GAP * 2f) / 3f
            val stats = listOf(
                model.minLabel to "Ελάχιστο",
                model.averageLabel to "Μέσος όρος",
                model.maxLabel to "Μέγιστο",
            )
            stats.forEachIndexed { index, (value, label) ->
                val tileLeft = contentLeft + index * (tileWidth + STAT_GAP)
                val tileRect = RectF(tileLeft, y, tileLeft + tileWidth, y + STAT_TILE_HEIGHT)
                drawStatTile(
                    canvas = canvas,
                    rect = tileRect,
                    value = value,
                    label = label,
                    boldTypeface = boldTypeface,
                    labelPaint = statLabelPaint,
                )
            }
        } finally {
            if (logoBitmap != null && !logoBitmap.isRecycled) {
                logoBitmap.recycle()
            }
        }

        return bitmap
    }

    private fun drawChartPlot(
        canvas: Canvas,
        plotRect: RectF,
        input: ChartShareInput,
        metricColor: Int,
        axisTickPaint: TextPaint,
    ) {
        val points = input.points
        val nonNullValues = points.mapNotNull { it.value }
        val (yMin, yMax) = computeYBounds(input.metric, nonNullValues)
        val ySpan = (yMax - yMin).coerceAtLeast(1f)

        val yTicks = 4
        val tickTexts = (0..yTicks).map { i ->
            val frac = i / yTicks.toFloat()
            formatYAxisTick(input.metric, yMin + frac * ySpan)
        }
        val maxTickWidth = tickTexts.maxOfOrNull { axisTickPaint.measureText(it) } ?: 0f
        val leftGutter = maxOf(PLOT_LEFT_GUTTER, maxTickWidth + 28f)

        val chartLeft = plotRect.left + leftGutter
        val chartRight = plotRect.right - PLOT_INNER_PAD_RIGHT
        val chartTop = plotRect.top + PLOT_INNER_PAD_TOP
        val chartBottom = plotRect.bottom - PLOT_BOTTOM_GUTTER
        val chartWidth = (chartRight - chartLeft).coerceAtLeast(1f)
        val chartHeight = (chartBottom - chartTop).coerceAtLeast(1f)

        fun valueToY(value: Float): Float {
            val normalized = ((value - yMin) / ySpan).coerceIn(0f, 1f)
            return chartBottom - normalized * chartHeight
        }

        // Gridlines & Y-axis labels
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = CreamOutlineVariant.toArgb()
        }
        for (i in 0..yTicks) {
            val frac = i / yTicks.toFloat()
            val yPos = chartBottom - frac * chartHeight
            canvas.drawLine(chartLeft, yPos, chartRight, yPos, gridPaint)

            val tickText = tickTexts[i]
            val tickWidth = axisTickPaint.measureText(tickText)
            canvas.drawText(
                tickText,
                chartLeft - 14f - tickWidth,
                centeredBaseline(yPos, axisTickPaint),
                axisTickPaint,
            )
        }

        // X-axis non-overlapping labels
        val placedLabels = selectNonOverlappingXAxisLabels(
            totalCount = points.size,
            leftPad = chartLeft,
            chartWidth = chartWidth,
            canvasWidth = plotRect.right - 10f,
            labelWidthAt = { idx ->
                axisTickPaint.measureText(GreekFormatters.formatDayMonth(points[idx].date))
            },
            minGapPx = 22f,
            maxLabels = 5,
        )
        val xLabelY = chartBottom + 34f
        placedLabels.forEach { placed ->
            val text = GreekFormatters.formatDayMonth(points[placed.index].date)
            canvas.drawText(text, placed.leftX, xLabelY, axisTickPaint)
        }

        // Split into contiguous non-null segments
        val segments = mutableListOf<List<Pair<Float, Float>>>()
        var currentSegment = mutableListOf<Pair<Float, Float>>()
        points.forEachIndexed { idx, point ->
            val value = point.value
            if (value != null) {
                val x = indexToX(idx, points.size, chartLeft, chartWidth)
                val y = valueToY(value)
                currentSegment.add(x to y)
            } else if (currentSegment.isNotEmpty()) {
                segments.add(currentSegment)
                currentSegment = mutableListOf()
            }
        }
        if (currentSegment.isNotEmpty()) {
            segments.add(currentSegment)
        }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = metricColor
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f,
                chartTop,
                0f,
                chartBottom,
                withAlpha(metricColor, 0.22f),
                withAlpha(metricColor, 0.02f),
                Shader.TileMode.CLAMP,
            )
        }
        val pointHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = PURE_WHITE
        }
        val pointFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = metricColor
        }

        // Vertical gradient fills beneath segments with >= 2 points
        segments.forEach { seg ->
            if (seg.size >= 2) {
                val areaPath = Path().apply {
                    moveTo(seg.first().first, chartBottom)
                    seg.forEach { (x, y) -> lineTo(x, y) }
                    lineTo(seg.last().first, chartBottom)
                    close()
                }
                canvas.drawPath(areaPath, fillPaint)
            }
        }

        // Crisp metric line segments
        segments.forEach { seg ->
            if (seg.size >= 2) {
                val linePath = Path().apply {
                    moveTo(seg.first().first, seg.first().second)
                    for (i in 1 until seg.size) {
                        lineTo(seg[i].first, seg[i].second)
                    }
                }
                canvas.drawPath(linePath, linePaint)
            }
        }

        // Solid point markers with white halo for high contrast
        val isSinglePoint = nonNullValues.size == 1
        val pointRadius = if (isSinglePoint) 10.5f else 8f
        val haloRadius = pointRadius + 3f
        segments.forEach { seg ->
            seg.forEach { (x, y) ->
                canvas.drawCircle(x, y, haloRadius, pointHaloPaint)
                canvas.drawCircle(x, y, pointRadius, pointFillPaint)
            }
        }
    }

    private fun drawStatTile(
        canvas: Canvas,
        rect: RectF,
        value: String,
        label: String,
        boldTypeface: Typeface,
        labelPaint: TextPaint,
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = CreamSurfaceLow.toArgb()
        }
        canvas.drawRoundRect(rect, STAT_TILE_RADIUS, STAT_TILE_RADIUS, fillPaint)

        val maxValueWidth = (rect.width() - STAT_TILE_PAD_H * 2f).coerceAtLeast(80f)
        val valuePaint = textPaint(34f, CreamInk.toArgb(), boldTypeface).apply {
            fontFeatureSettings = "tnum"
        }
        var size = 34f
        while (size > 20f && valuePaint.measureText(value) > maxValueWidth) {
            size -= 1.5f
            valuePaint.textSize = size
        }

        val valueHeight = lineHeight(valuePaint)
        val labelHeight = lineHeight(labelPaint)
        val gap = 8f
        val blockTop = rect.top + (rect.height() - (valueHeight + gap + labelHeight)) / 2f

        val valueWidth = valuePaint.measureText(value)
        canvas.drawText(
            value,
            rect.centerX() - valueWidth / 2f,
            baselineFromTop(blockTop, valuePaint),
            valuePaint,
        )

        val labelWidth = labelPaint.measureText(label)
        canvas.drawText(
            label,
            rect.centerX() - labelWidth / 2f,
            baselineFromTop(blockTop + valueHeight + gap, labelPaint),
            labelPaint,
        )
    }

    private fun withAlpha(color: Int, alphaFraction: Float): Int {
        val alpha = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun textPaint(
        sizePx: Float,
        color: Int,
        typeface: Typeface,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sizePx
        this.color = color
        this.typeface = typeface
        if (alignment == Layout.Alignment.ALIGN_CENTER) {
            textAlign = Paint.Align.LEFT
        }
    }

    private fun buildStaticLayout(
        text: String,
        paint: TextPaint,
        widthPx: Int,
        lineSpacingMultiplier: Float,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
    ): StaticLayout = StaticLayout.Builder
        .obtain(text, 0, text.length, paint, widthPx.coerceAtLeast(1))
        .setAlignment(alignment)
        .setLineSpacing(0f, lineSpacingMultiplier)
        .setIncludePad(false)
        .build()

    private fun drawStaticLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.withTranslation(x, y) {
            layout.draw(this)
        }
    }

    private fun lineHeight(paint: Paint): Float {
        val fm = paint.fontMetrics
        return fm.descent - fm.ascent
    }

    private fun baselineFromTop(topY: Float, paint: Paint): Float =
        topY - paint.fontMetrics.ascent

    private fun centeredBaseline(centerY: Float, paint: Paint): Float {
        val fm = paint.fontMetrics
        return centerY - (fm.ascent + fm.descent) / 2f
    }
}
