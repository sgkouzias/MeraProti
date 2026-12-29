package com.dayone.app.ui.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import com.dayone.app.domain.formatter.BabyTitleFormatter
import com.dayone.app.domain.formatter.DATE_NUMERIC_FORMATTER
import com.dayone.app.domain.formatter.DAY_MONTH_SHORT_FORMATTER
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.FeedingBreakdownFormatter
import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SelectedDatesShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.formatter.SummarySharePrivacyOptions
import com.dayone.app.domain.formatter.SupplementKpiFormatter
import com.dayone.app.domain.formatter.WeightDeltaFormatter
import com.dayone.app.domain.formatter.formatTimeMinutes
import com.dayone.app.domain.formatter.formatWeightGramsAndKg
import com.dayone.app.domain.formatter.normalizeWhitespace
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.HeightDeltaSummary
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.SummaryNoteEntry
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.computeSupplementPerFeedingMl
import com.dayone.app.ui.theme.CategoryFeedingsContainerLight
import com.dayone.app.ui.theme.CategoryFeedingsLight
import com.dayone.app.ui.theme.CategoryFeedingsOnContainerLight
import com.dayone.app.ui.theme.CategoryHeightContainerLight
import com.dayone.app.ui.theme.CategoryHeightLight
import com.dayone.app.ui.theme.CategoryHeightOnContainerLight
import com.dayone.app.ui.theme.CategoryStoolContainerLight
import com.dayone.app.ui.theme.CategoryStoolLight
import com.dayone.app.ui.theme.CategoryStoolOnContainerLight
import com.dayone.app.ui.theme.CategorySupplementContainerLight
import com.dayone.app.ui.theme.CategorySupplementLight
import com.dayone.app.ui.theme.CategorySupplementOnContainerLight
import com.dayone.app.ui.theme.CategoryUrineContainerLight
import com.dayone.app.ui.theme.CategoryUrineLight
import com.dayone.app.ui.theme.CategoryUrineOnContainerLight
import com.dayone.app.ui.theme.CategoryWeightContainerLight
import com.dayone.app.ui.theme.CategoryWeightLight
import com.dayone.app.ui.theme.CategoryWeightOnContainerLight
import com.dayone.app.ui.theme.CreamInk
import com.dayone.app.ui.theme.CreamMutedInk
import com.dayone.app.ui.theme.CreamOutlineVariant
import com.dayone.app.ui.theme.CreamSurface
import com.dayone.app.ui.theme.CreamSurfaceLow
import com.dayone.app.ui.theme.SunAmber
import com.dayone.app.ui.theme.SunOnContainer
import com.dayone.app.ui.util.GreekFormatters
import kotlin.math.roundToInt

/** Pure-Kotlin presentation model rendered by [DaySummaryCardRenderer] into an offline PNG card. */
data class DaySummaryCardModel(
    val brandTitle: String = "Μέρα Πρώτη",
    val numericDateLabel: String,
    val fullDateLabel: String,
    val ageLabel: String? = null,
    val headerTitle: String,
    val feedingsValue: String,
    val feedingsSubtitle: String?,
    val supplementValue: String,
    val supplementSubtitle: String?,
    val urineValue: String,
    val stoolValue: String,
    val weightValue: String,
    val weightStatusBadge: String?,
    val weightDeltaLabel: String?,
    val hasWeight: Boolean,
    val notes: List<String>,
    val overflowNotesCount: Int,
    val heightValue: String? = null,
    val heightStatusBadge: String? = null,
    val heightDeltaLabel: String? = null,
    val hasHeight: Boolean = false,
)

/** Builds and renders a clean, warm-linen Greek daily summary card PNG completely offline. */
object DaySummaryCardRenderer {

    const val DEFAULT_CARD_WIDTH_PX = 1080
    const val MAX_RENDERED_NOTES = 12

    private const val TILE_CORNER_RADIUS = 26f
    private const val NOTES_CORNER_RADIUS = 24f
    private const val TILE_GAP = 24f
    private const val SECTION_GAP = 28f
    private const val TILE_PADDING_H = 30f
    private const val TILE_PADDING_V = 26f

    internal fun buildFeedingsCardSubtitle(
        totalFeedings: Int,
        feedingBreakdown: FeedingBreakdown = FeedingBreakdown.EMPTY,
    ): String? {
        if (totalFeedings <= 0) return "χωρίς καταγραφή"
        return FeedingBreakdownFormatter.formatGreekBreakdownDetails(
            total = totalFeedings,
            breakdown = feedingBreakdown,
        )
    }

    internal fun computeMetricTileHeight(
        labelLineHeight: Float,
        valueLineHeight: Float,
        subtitleHeightPx: Int?,
        minHeightWithoutSubtitle: Float = 156f,
        minHeightWithSubtitle: Float = 190f,
    ): Float {
        val baseHeight = TILE_PADDING_V * 2f + labelLineHeight + 10f + valueLineHeight
        if (subtitleHeightPx == null || subtitleHeightPx <= 0) {
            return maxOf(minHeightWithoutSubtitle, baseHeight)
        }
        return maxOf(minHeightWithSubtitle, baseHeight + 8f + subtitleHeightPx)
    }

    /** Maps a [DayShareSummaryInput] into display-ready Greek strings for the summary PNG card. */
    fun buildDaySummaryCardModel(
        input: DayShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): DaySummaryCardModel {
        val effective = input.applyPrivacy(privacyOptions)
        val cleanName = normalizeWhitespace(effective.babyName)
        val headerTitle = if (cleanName != null) {
            val genitiveName = BabyTitleFormatter.inflectGreekNameToGenitive(cleanName, effective.babyGender)
            "Σύνοψη ημέρας $genitiveName"
        } else {
            "Σύνοψη ημέρας"
        }

        val feedingsSubtitle = buildFeedingsCardSubtitle(
            totalFeedings = effective.feedingCount,
            feedingBreakdown = effective.feedingBreakdown,
        )

        val kpi = computeSupplementPerFeedingMl(effective.totalSupplementMl, effective.feedingCount)
        val supplementSubtitle = when {
            kpi != null -> SupplementKpiFormatter.formatCompact(kpi)
            effective.totalSupplementMl == 0 -> "χωρίς συμπλήρωμα"
            else -> null
        }

        val weight = effective.weightDisplay
        val weightValue = if (weight != null) {
            formatWeightGramsAndKg(weight.grams)
        } else {
            "Δεν έχει καταχωρηθεί"
        }
        val weightStatusBadge = when {
            weight == null -> null
            weight.isActual -> "Πραγματική ζύγιση"
            else -> "Από ${DATE_NUMERIC_FORMATTER.format(weight.measuredOnDate)}"
        }
        val weightDeltaLabel = if (weight?.isActual == true && effective.weightDelta?.hasAnyDelta == true) {
            WeightDeltaFormatter.formatCompact(effective.weightDelta)
        } else {
            null
        }

        val height = effective.heightDisplay
        val heightValue = height?.let { HeightFormatter.formatHeight(it.heightMm) }
        val heightStatusBadge = when {
            height == null -> null
            height.isActual -> "Πραγματική μέτρηση"
            else -> "Από ${DATE_NUMERIC_FORMATTER.format(height.measuredOnDate)}"
        }
        val heightDeltaLabel = if (height?.isActual == true && effective.heightDelta?.hasAnyDelta == true) {
            HeightFormatter.formatDeltaCompact(effective.heightDelta)
        } else {
            null
        }

        val sortedNotes = SummaryShareFormatter.normalizeSortedNotes(effective.notes)
        val visibleNotes = sortedNotes
            .take(MAX_RENDERED_NOTES)
            .map { entry -> "• ${formatTimeMinutes(entry.timeMinutesOfDay)} — ${entry.note}" }
        val overflowNotesCount = (sortedNotes.size - visibleNotes.size).coerceAtLeast(0)

        val ageLabel = when {
            effective.ageLabel != null -> "Ηλικία: ${effective.ageLabel}"
            effective.isBeforeBirthDate -> "Ηλικία: —"
            else -> null
        }

        return DaySummaryCardModel(
            numericDateLabel = DATE_NUMERIC_FORMATTER.format(effective.date),
            fullDateLabel = GreekFormatters.formatFullDate(effective.date),
            ageLabel = ageLabel,
            headerTitle = headerTitle,
            feedingsValue = effective.feedingCount.toString(),
            feedingsSubtitle = feedingsSubtitle,
            supplementValue = "${effective.totalSupplementMl} ml",
            supplementSubtitle = supplementSubtitle,
            urineValue = effective.urineCount.toString(),
            stoolValue = effective.stoolCount.toString(),
            weightValue = weightValue,
            weightStatusBadge = weightStatusBadge,
            weightDeltaLabel = weightDeltaLabel,
            hasWeight = weight != null,
            notes = visibleNotes,
            overflowNotesCount = overflowNotesCount,
            heightValue = heightValue,
            heightStatusBadge = heightStatusBadge,
            heightDeltaLabel = heightDeltaLabel,
            hasHeight = height != null,
        )
    }

    /** Maps any [SummarySharePayload] into display-ready Greek strings for the PNG card. */
    fun buildSummaryCardModel(
        payload: SummarySharePayload,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): DaySummaryCardModel = when (payload) {
        is SummarySharePayload.Day -> buildDaySummaryCardModel(payload.input, privacyOptions)
        is SummarySharePayload.Month -> buildPeriodSummaryCardModel(payload.input, privacyOptions)
        is SummarySharePayload.SelectedDates -> buildSelectedDatesSummaryCardModel(payload.input, privacyOptions)
    }

    /** Maps a [PeriodShareSummaryInput] into display-ready Greek strings for the monthly PNG card. */
    fun buildPeriodSummaryCardModel(
        input: PeriodShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): DaySummaryCardModel {
        val effective = input.applyPrivacy(privacyOptions)
        val headerTitle = formatCardTitle("Σύνοψη μήνα", effective.babyName, effective.babyGender)
        val pillLabel = if (effective.loggedDaysCount > 0) {
            val unit = if (effective.loggedDaysCount == 1) "ημέρα" else "ημέρες"
            "${effective.loggedDaysCount} $unit"
        } else {
            "Μήνας"
        }
        val (visibleNotes, overflowCount) = formatCardNotes(effective.notes, includeDate = true)
        val ageLabel = effective.ageLabel?.let {
            val prefix = if (effective.isCurrentMonthAge) "Ηλικία σήμερα" else "Ηλικία"
            "$prefix: $it"
        }
        return buildAggregateCardModel(
            headerTitle = headerTitle,
            pillLabel = pillLabel,
            subtitleLabel = effective.periodLabel,
            ageLabel = ageLabel,
            totalFeedings = effective.totalFeedings,
            feedingBreakdown = effective.feedingBreakdown,
            totalSupplementMl = effective.totalSupplementMl,
            supplementPerFeedingMl = computeSupplementPerFeedingMl(effective.totalSupplementMl, effective.totalFeedings),
            totalUrineCount = effective.totalUrineCount,
            totalStoolCount = effective.totalStoolCount,
            latestWeight = effective.latestWeight,
            latestWeightDelta = effective.latestWeightDelta,
            visibleNotes = visibleNotes,
            overflowNotesCount = overflowCount,
            latestHeight = effective.latestHeight,
            latestHeightDelta = effective.latestHeightDelta,
        )
    }

    /** Maps a [SelectedDatesShareSummaryInput] into display-ready Greek strings for the selected-dates PNG card. */
    fun buildSelectedDatesSummaryCardModel(
        input: SelectedDatesShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): DaySummaryCardModel {
        val effective = input.applyPrivacy(privacyOptions)
        val summary = effective.summary
        val headerTitle = formatCardTitle("Σύνοψη επιλεγμένων", effective.babyName, effective.babyGender)
        val pillLabel = if (summary.selectedDaysCount > 0) {
            val unit = if (summary.selectedDaysCount == 1) "ημέρα" else "ημέρες"
            "${summary.selectedDaysCount} $unit"
        } else {
            "Επιλεγμένες"
        }
        val datesLabel = SummaryShareFormatter.formatSelectedDatesLabel(summary.selectedDates)
        val subtitleSuffix = when {
            summary.selectedDaysCount <= 0 -> ""
            summary.loggedDaysCount == summary.selectedDaysCount -> ""
            summary.loggedDaysCount == 0 -> " • χωρίς καταγραφές"
            else -> " • ${summary.loggedDaysCount} με καταγραφή"
        }
        val subtitleLabel = if (datesLabel.isNotBlank()) "$datesLabel$subtitleSuffix" else "Επιλεγμένες ημέρες"
        val (visibleNotes, overflowCount) = formatCardNotes(summary.notes, includeDate = true)
        val ageLabel = summary.ageRangeLabel?.let { "Ηλικία: $it" }
        return buildAggregateCardModel(
            headerTitle = headerTitle,
            pillLabel = pillLabel,
            subtitleLabel = subtitleLabel,
            ageLabel = ageLabel,
            totalFeedings = summary.totalFeedings,
            feedingBreakdown = summary.feedingBreakdown,
            totalSupplementMl = summary.totalSupplementMl,
            supplementPerFeedingMl = summary.supplementPerFeedingMl,
            totalUrineCount = summary.totalUrineCount,
            totalStoolCount = summary.totalStoolCount,
            latestWeight = summary.latestWeight,
            latestWeightDelta = summary.latestWeightDelta,
            visibleNotes = visibleNotes,
            overflowNotesCount = overflowCount,
            latestHeight = summary.latestHeight,
            latestHeightDelta = summary.latestHeightDelta,
        )
    }

    private fun buildAggregateCardModel(
        headerTitle: String,
        pillLabel: String,
        subtitleLabel: String,
        ageLabel: String? = null,
        totalFeedings: Int,
        feedingBreakdown: FeedingBreakdown = FeedingBreakdown.EMPTY,
        totalSupplementMl: Int,
        supplementPerFeedingMl: Float?,
        totalUrineCount: Int,
        totalStoolCount: Int,
        latestWeight: WeightDisplay?,
        latestWeightDelta: WeightDeltaSummary?,
        visibleNotes: List<String>,
        overflowNotesCount: Int,
        latestHeight: HeightDisplay? = null,
        latestHeightDelta: HeightDeltaSummary? = null,
    ): DaySummaryCardModel {
        val feedingsSubtitle = buildFeedingsCardSubtitle(
            totalFeedings = totalFeedings,
            feedingBreakdown = feedingBreakdown,
        )
        val supplementSubtitle = when {
            supplementPerFeedingMl != null -> SupplementKpiFormatter.formatCompact(supplementPerFeedingMl)
            totalSupplementMl == 0 -> "χωρίς συμπλήρωμα"
            else -> null
        }
        val weightValue = latestWeight?.let { formatWeightGramsAndKg(it.grams) } ?: "Δεν έχει καταχωρηθεί"
        val weightStatusBadge = when {
            latestWeight == null -> null
            latestWeight.isActual -> "Πραγματική (${DATE_NUMERIC_FORMATTER.format(latestWeight.measuredOnDate)})"
            else -> "Από ${DATE_NUMERIC_FORMATTER.format(latestWeight.measuredOnDate)}"
        }
        val weightDeltaLabel = if (latestWeight?.isActual == true && latestWeightDelta?.hasAnyDelta == true) {
            WeightDeltaFormatter.formatCompact(latestWeightDelta)
        } else {
            null
        }
        val heightValue = latestHeight?.let { HeightFormatter.formatHeight(it.heightMm) }
        val heightStatusBadge = when {
            latestHeight == null -> null
            latestHeight.isActual -> "Πραγματική (${DATE_NUMERIC_FORMATTER.format(latestHeight.measuredOnDate)})"
            else -> "Από ${DATE_NUMERIC_FORMATTER.format(latestHeight.measuredOnDate)}"
        }
        val heightDeltaLabel = if (latestHeight?.isActual == true && latestHeightDelta?.hasAnyDelta == true) {
            HeightFormatter.formatDeltaCompact(latestHeightDelta)
        } else {
            null
        }
        return DaySummaryCardModel(
            numericDateLabel = pillLabel,
            fullDateLabel = subtitleLabel,
            ageLabel = ageLabel,
            headerTitle = headerTitle,
            feedingsValue = totalFeedings.toString(),
            feedingsSubtitle = feedingsSubtitle,
            supplementValue = "$totalSupplementMl ml",
            supplementSubtitle = supplementSubtitle,
            urineValue = totalUrineCount.toString(),
            stoolValue = totalStoolCount.toString(),
            weightValue = weightValue,
            weightStatusBadge = weightStatusBadge,
            weightDeltaLabel = weightDeltaLabel,
            hasWeight = latestWeight != null,
            notes = visibleNotes,
            overflowNotesCount = overflowNotesCount,
            heightValue = heightValue,
            heightStatusBadge = heightStatusBadge,
            heightDeltaLabel = heightDeltaLabel,
            hasHeight = latestHeight != null,
        )
    }

    private fun formatCardTitle(prefix: String, babyName: String?, babyGender: BabyGender?): String {
        val cleanName = normalizeWhitespace(babyName)
        return if (cleanName != null) {
            val genitiveName = BabyTitleFormatter.inflectGreekNameToGenitive(cleanName, babyGender)
            "$prefix $genitiveName"
        } else {
            prefix
        }
    }

    private fun formatCardNotes(notes: List<SummaryNoteEntry>, includeDate: Boolean): Pair<List<String>, Int> {
        val sortedNotes = SummaryShareFormatter.normalizeSortedNotes(notes)
        val spansMultipleYears = includeDate &&
            sortedNotes.isNotEmpty() &&
            sortedNotes.first().date.year != sortedNotes.last().date.year
        val visible = sortedNotes
            .take(MAX_RENDERED_NOTES)
            .map { entry ->
                val timeText = formatTimeMinutes(entry.timeMinutesOfDay)
                if (includeDate) {
                    val dateText = if (spansMultipleYears) {
                        DATE_NUMERIC_FORMATTER.format(entry.date)
                    } else {
                        DAY_MONTH_SHORT_FORMATTER.format(entry.date)
                    }
                    "• $dateText $timeText — ${entry.note}"
                } else {
                    "• $timeText — ${entry.note}"
                }
            }
        val overflow = (sortedNotes.size - visible.size).coerceAtLeast(0)
        return visible to overflow
    }

    /**
     * Renders [input] onto an `ARGB_8888` [Bitmap] using Android Canvas and warm-linen MeraProti
     * palette colors. Caller owns and should recycle the returned [Bitmap].
     */
    fun renderDaySummaryCardBitmap(
        context: Context,
        input: DayShareSummaryInput,
        cardWidthPx: Int = DEFAULT_CARD_WIDTH_PX,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): Bitmap = renderSummaryCardBitmap(context, SummarySharePayload.Day(input), cardWidthPx, privacyOptions)

    /**
     * Renders any [SummarySharePayload] (Day, Month, or Selected Dates) onto an `ARGB_8888` [Bitmap]
     * using Android Canvas, subtle header logo badge, and warm-linen MeraProti palette colors.
     * Caller owns and should recycle the returned [Bitmap].
     */
    fun renderSummaryCardBitmap(
        context: Context,
        payload: SummarySharePayload,
        cardWidthPx: Int = DEFAULT_CARD_WIDTH_PX,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): Bitmap {
        val model = buildSummaryCardModel(payload, privacyOptions)
        val width = cardWidthPx.coerceAtLeast(480)
        val logoSpec = SummaryCardLogoLoader.computeSubtleLogoSpec(width)
        val contentLeft = SHARE_CARD_OUTER_MARGIN + SHARE_CARD_PADDING
        val contentWidth = (width - 2f * contentLeft).roundToInt().coerceAtLeast(240)
        val halfTileWidth = (contentWidth - TILE_GAP) / 2f

        val regularTypeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val mediumTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val boldTypeface = Typeface.create("sans-serif", Typeface.BOLD)

        val brandMeraPaint = shareCardTextPaint(28f, CreamMutedInk.copy(alpha = 0.90f).toArgb(), mediumTypeface)
        val brandProtiPaint = shareCardTextPaint(28f, SunAmber.copy(alpha = 0.88f).toArgb(), boldTypeface)
        val datePillTextPaint = shareCardTextPaint(25f, SunOnContainer.toArgb(), mediumTypeface)

        val titlePaint = shareCardTextPaint(44f, CreamInk.toArgb(), boldTypeface)
        val subtitlePaint = shareCardTextPaint(28f, CreamMutedInk.toArgb(), regularTypeface)
        val agePaint = shareCardTextPaint(26f, SunAmber.toArgb(), mediumTypeface)

        val feedingsLabelPaint = shareCardTextPaint(24f, CategoryFeedingsLight.toArgb(), mediumTypeface)
        val feedingsValuePaint = shareCardTextPaint(48f, CategoryFeedingsOnContainerLight.toArgb(), boldTypeface)
        val feedingsSubPaint = shareCardTextPaint(22f, CategoryFeedingsLight.toArgb(), regularTypeface)

        val supplementLabelPaint = shareCardTextPaint(24f, CategorySupplementLight.toArgb(), mediumTypeface)
        val supplementValuePaint = shareCardTextPaint(44f, CategorySupplementOnContainerLight.toArgb(), boldTypeface)
        val supplementSubPaint = shareCardTextPaint(22f, CategorySupplementLight.toArgb(), regularTypeface)

        val urineLabelPaint = shareCardTextPaint(24f, CategoryUrineLight.toArgb(), mediumTypeface)
        val urineValuePaint = shareCardTextPaint(48f, CategoryUrineOnContainerLight.toArgb(), boldTypeface)

        val stoolLabelPaint = shareCardTextPaint(24f, CategoryStoolLight.toArgb(), mediumTypeface)
        val stoolValuePaint = shareCardTextPaint(48f, CategoryStoolOnContainerLight.toArgb(), boldTypeface)

        val weightLabelColor = if (model.hasWeight) CategoryWeightLight else CreamMutedInk
        val weightValueColor = if (model.hasWeight) CategoryWeightOnContainerLight else CreamMutedInk
        val weightLabelPaint = shareCardTextPaint(25f, weightLabelColor.toArgb(), mediumTypeface)
        val weightBadgePaint = shareCardTextPaint(22f, weightLabelColor.toArgb(), mediumTypeface)
        val weightValuePaint = shareCardTextPaint(38f, weightValueColor.toArgb(), boldTypeface)
        val weightDeltaPaint = shareCardTextPaint(25f, CategoryWeightLight.toArgb(), mediumTypeface)

        val heightLabelPaint = shareCardTextPaint(25f, CategoryHeightLight.toArgb(), mediumTypeface)
        val heightBadgePaint = shareCardTextPaint(22f, CategoryHeightLight.toArgb(), mediumTypeface)
        val heightValuePaint = shareCardTextPaint(38f, CategoryHeightOnContainerLight.toArgb(), boldTypeface)
        val heightDeltaPaint = shareCardTextPaint(25f, CategoryHeightLight.toArgb(), mediumTypeface)

        val notesHeaderPaint = shareCardTextPaint(26f, CreamMutedInk.toArgb(), boldTypeface)
        val noteTextPaint = shareCardTextPaint(25f, CreamInk.toArgb(), regularTypeface)
        val noteOverflowPaint = shareCardTextPaint(23f, CreamMutedInk.toArgb(), mediumTypeface)

        // Pre-measure wrapped text blocks so bitmap height matches content exactly.
        val titleLayout = buildShareStaticLayout(model.headerTitle, titlePaint, contentWidth, 1.15f)
        val subtitleLayout = buildShareStaticLayout(model.fullDateLabel, subtitlePaint, contentWidth, 1.2f)
        val ageLayout = model.ageLabel?.let {
            buildShareStaticLayout(it, agePaint, contentWidth, 1.2f)
        }

        val weightInnerWidth = (contentWidth - 2f * TILE_PADDING_H).roundToInt().coerceAtLeast(160)
        val weightValueLayout = buildShareStaticLayout(model.weightValue, weightValuePaint, weightInnerWidth, 1.18f)
        val weightDeltaLayout = model.weightDeltaLabel?.let {
            buildShareStaticLayout(it, weightDeltaPaint, weightInnerWidth, 1.22f)
        }
        val heightValueLayout = if (model.hasHeight && model.heightValue != null) {
            buildShareStaticLayout(model.heightValue, heightValuePaint, weightInnerWidth, 1.18f)
        } else {
            null
        }
        val heightDeltaLayout = if (model.hasHeight) {
            model.heightDeltaLabel?.let {
                buildShareStaticLayout(it, heightDeltaPaint, weightInnerWidth, 1.22f)
            }
        } else {
            null
        }

        val noteInnerWidth = (contentWidth - 2f * TILE_PADDING_H).roundToInt().coerceAtLeast(160)
        val noteLayouts = model.notes.map { buildShareStaticLayout(it, noteTextPaint, noteInnerWidth, 1.25f) }

        val badgeDiameter = (logoSpec.sizePx + logoSpec.badgePaddingPx * 2).toFloat()
        val headerRowHeight = maxOf(badgeDiameter, 62f)
        val dividerGapTop = 26f
        val dividerGapBottom = 30f

        val tileInnerWidth = (halfTileWidth - 2f * TILE_PADDING_H).roundToInt().coerceAtLeast(120)
        val feedingsSubLayout = model.feedingsSubtitle?.let {
            buildShareStaticLayout(it, feedingsSubPaint, tileInnerWidth, 1.18f)
        }
        val supplementSubLayout = model.supplementSubtitle?.let {
            buildShareStaticLayout(it, supplementSubPaint, tileInnerWidth, 1.18f)
        }
        val row1HasSubtitle = feedingsSubLayout != null || supplementSubLayout != null
        val row1Height = if (row1HasSubtitle) {
            maxOf(
                computeMetricTileHeight(
                    labelLineHeight = shareTextLineHeight(feedingsLabelPaint),
                    valueLineHeight = shareTextLineHeight(feedingsValuePaint),
                    subtitleHeightPx = feedingsSubLayout?.height,
                ),
                computeMetricTileHeight(
                    labelLineHeight = shareTextLineHeight(supplementLabelPaint),
                    valueLineHeight = shareTextLineHeight(supplementValuePaint),
                    subtitleHeightPx = supplementSubLayout?.height,
                ),
            )
        } else {
            156f
        }
        val row2Height = 148f

        val weightHeaderHeight = 36f
        val weightContentHeight = weightHeaderHeight + 14f + weightValueLayout.height +
            (weightDeltaLayout?.let { 12f + it.height } ?: 0f)
        val weightCardHeight = TILE_PADDING_V * 2f + weightContentHeight
        val heightCardHeight = if (heightValueLayout != null) {
            val heightContentHeight = weightHeaderHeight + 14f + heightValueLayout.height +
                (heightDeltaLayout?.let { 12f + it.height } ?: 0f)
            TILE_PADDING_V * 2f + heightContentHeight
        } else {
            0f
        }

        val notesCardHeight = if (noteLayouts.isNotEmpty()) {
            val notesBodyHeight = noteLayouts.sumOf { it.height } + (noteLayouts.size - 1).coerceAtLeast(0) * 14f
            val overflowHeight = if (model.overflowNotesCount > 0) 14f + shareTextLineHeight(noteOverflowPaint) else 0f
            TILE_PADDING_V * 2f + shareTextLineHeight(notesHeaderPaint) + 18f + notesBodyHeight + overflowHeight
        } else {
            0f
        }

        var measuredCardHeight = SHARE_CARD_PADDING +
            headerRowHeight + dividerGapTop + dividerGapBottom +
            titleLayout.height + 10f + subtitleLayout.height +
            (ageLayout?.let { 8f + it.height } ?: 0f) + 34f +
            row1Height + TILE_GAP +
            row2Height + TILE_GAP +
            weightCardHeight +
            (if (heightCardHeight > 0f) TILE_GAP + heightCardHeight else 0f) +
            (if (notesCardHeight > 0f) SECTION_GAP + notesCardHeight else 0f) +
            SHARE_CARD_PADDING

        // Ensure comfortable rounding and bottom margin.
        val totalHeight = (measuredCardHeight + SHARE_CARD_OUTER_MARGIN * 2f).roundToInt().coerceAtLeast(640)
        measuredCardHeight = totalHeight - SHARE_CARD_OUTER_MARGIN * 2f

        val bitmap = createBitmap(width, totalHeight)
        val canvas = Canvas(bitmap)
        val logoBitmap = SummaryCardLogoLoader.loadHeaderLogoBitmap(context, logoSpec.sizePx)

        try {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = CreamOutlineVariant.toArgb()
            }
            var y = drawShareCardFrameAndHeader(
                canvas = canvas,
                width = width,
                cardHeight = measuredCardHeight,
                contentLeft = contentLeft,
                contentWidth = contentWidth,
                badgeDiameter = badgeDiameter,
                headerRowHeight = headerRowHeight,
                dividerGapTop = dividerGapTop,
                dividerGapBottom = dividerGapBottom,
                logoSpec = logoSpec,
                logoBitmap = logoBitmap,
                brandMeraPaint = brandMeraPaint,
                brandProtiPaint = brandProtiPaint,
                pillTextPaint = datePillTextPaint,
                pillLabel = model.numericDateLabel,
                fillPaint = fillPaint,
                strokePaint = strokePaint,
            )

            // Title block
            drawShareStaticLayout(canvas, titleLayout, contentLeft, y)
            y += titleLayout.height + 10f
            drawShareStaticLayout(canvas, subtitleLayout, contentLeft, y)
            y += subtitleLayout.height
            ageLayout?.let {
                y += 8f
                drawShareStaticLayout(canvas, it, contentLeft, y)
                y += it.height
            }
            y += 34f

            // Row 1: Θηλασμοί & Συμπλήρωμα
            val feedingsRect = RectF(contentLeft, y, contentLeft + halfTileWidth, y + row1Height)
            val supplementRect = RectF(
                contentLeft + halfTileWidth + TILE_GAP,
                y,
                contentLeft + contentWidth,
                y + row1Height,
            )
            drawMetricTile(
                canvas = canvas,
                rect = feedingsRect,
                containerColor = CategoryFeedingsContainerLight.toArgb(),
                label = "Θηλασμοί",
                value = model.feedingsValue,
                labelPaint = feedingsLabelPaint,
                valuePaint = feedingsValuePaint,
                subtitleLayout = feedingsSubLayout,
            )
            drawMetricTile(
                canvas = canvas,
                rect = supplementRect,
                containerColor = CategorySupplementContainerLight.toArgb(),
                label = "Συμπλήρωμα",
                value = model.supplementValue,
                labelPaint = supplementLabelPaint,
                valuePaint = supplementValuePaint,
                subtitleLayout = supplementSubLayout,
            )
            y += row1Height + TILE_GAP

            // Row 2: Ούρηση & Κένωση
            val urineRect = RectF(contentLeft, y, contentLeft + halfTileWidth, y + row2Height)
            val stoolRect = RectF(
                contentLeft + halfTileWidth + TILE_GAP,
                y,
                contentLeft + contentWidth,
                y + row2Height,
            )
            drawMetricTile(
                canvas = canvas,
                rect = urineRect,
                containerColor = CategoryUrineContainerLight.toArgb(),
                label = "Ούρηση",
                value = model.urineValue,
                labelPaint = urineLabelPaint,
                valuePaint = urineValuePaint,
            )
            drawMetricTile(
                canvas = canvas,
                rect = stoolRect,
                containerColor = CategoryStoolContainerLight.toArgb(),
                label = "Κένωση",
                value = model.stoolValue,
                labelPaint = stoolLabelPaint,
                valuePaint = stoolValuePaint,
            )
            y += row2Height + TILE_GAP

            // Row 3: Full-width Weight card
            val weightRect = RectF(contentLeft, y, contentLeft + contentWidth, y + weightCardHeight)
            fillPaint.color = if (model.hasWeight) {
                CategoryWeightContainerLight.toArgb()
            } else {
                CreamSurfaceLow.toArgb()
            }
            canvas.drawRoundRect(weightRect, TILE_CORNER_RADIUS, TILE_CORNER_RADIUS, fillPaint)

            val weightHeaderCenterY = weightRect.top + TILE_PADDING_V + weightHeaderHeight / 2f
            canvas.drawText(
                "Βάρος",
                weightRect.left + TILE_PADDING_H,
                shareTextCenteredBaseline(weightHeaderCenterY, weightLabelPaint),
                weightLabelPaint,
            )

            model.weightStatusBadge?.let { badgeText ->
                val badgePadH = 16f
                val badgeH = 36f
                val badgeW = weightBadgePaint.measureText(badgeText) + badgePadH * 2f
                val badgeRect = RectF(
                    weightRect.right - TILE_PADDING_H - badgeW,
                    weightHeaderCenterY - badgeH / 2f,
                    weightRect.right - TILE_PADDING_H,
                    weightHeaderCenterY + badgeH / 2f,
                )
                fillPaint.color = CreamSurface.copy(alpha = 0.72f).toArgb()
                canvas.drawRoundRect(badgeRect, badgeH / 2f, badgeH / 2f, fillPaint)
                canvas.drawText(
                    badgeText,
                    badgeRect.left + badgePadH,
                    shareTextCenteredBaseline(weightHeaderCenterY, weightBadgePaint),
                    weightBadgePaint,
                )
            }

            var wy = weightRect.top + TILE_PADDING_V + weightHeaderHeight + 14f
            drawShareStaticLayout(canvas, weightValueLayout, weightRect.left + TILE_PADDING_H, wy)
            wy += weightValueLayout.height
            weightDeltaLayout?.let {
                wy += 12f
                drawShareStaticLayout(canvas, it, weightRect.left + TILE_PADDING_H, wy)
            }
            y += weightCardHeight

            // Optional full-width Height card
            if (heightValueLayout != null) {
                y += TILE_GAP
                val heightRect = RectF(contentLeft, y, contentLeft + contentWidth, y + heightCardHeight)
                fillPaint.color = CategoryHeightContainerLight.toArgb()
                canvas.drawRoundRect(heightRect, TILE_CORNER_RADIUS, TILE_CORNER_RADIUS, fillPaint)

                val heightHeaderCenterY = heightRect.top + TILE_PADDING_V + weightHeaderHeight / 2f
                canvas.drawText(
                    "Ύψος",
                    heightRect.left + TILE_PADDING_H,
                    shareTextCenteredBaseline(heightHeaderCenterY, heightLabelPaint),
                    heightLabelPaint,
                )

                model.heightStatusBadge?.let { badgeText ->
                    val badgePadH = 16f
                    val badgeH = 36f
                    val badgeW = heightBadgePaint.measureText(badgeText) + badgePadH * 2f
                    val badgeRect = RectF(
                        heightRect.right - TILE_PADDING_H - badgeW,
                        heightHeaderCenterY - badgeH / 2f,
                        heightRect.right - TILE_PADDING_H,
                        heightHeaderCenterY + badgeH / 2f,
                    )
                    fillPaint.color = CreamSurface.copy(alpha = 0.72f).toArgb()
                    canvas.drawRoundRect(badgeRect, badgeH / 2f, badgeH / 2f, fillPaint)
                    canvas.drawText(
                        badgeText,
                        badgeRect.left + badgePadH,
                        shareTextCenteredBaseline(heightHeaderCenterY, heightBadgePaint),
                        heightBadgePaint,
                    )
                }

                var hy = heightRect.top + TILE_PADDING_V + weightHeaderHeight + 14f
                drawShareStaticLayout(canvas, heightValueLayout, heightRect.left + TILE_PADDING_H, hy)
                hy += heightValueLayout.height
                heightDeltaLayout?.let {
                    hy += 12f
                    drawShareStaticLayout(canvas, it, heightRect.left + TILE_PADDING_H, hy)
                }
                y += heightCardHeight
            }

            // Optional Notes Card
            if (noteLayouts.isNotEmpty()) {
                y += SECTION_GAP
                val notesRect = RectF(contentLeft, y, contentLeft + contentWidth, y + notesCardHeight)
                fillPaint.color = CreamSurfaceLow.toArgb()
                canvas.drawRoundRect(notesRect, NOTES_CORNER_RADIUS, NOTES_CORNER_RADIUS, fillPaint)

                var ny = notesRect.top + TILE_PADDING_V
                canvas.drawText("Σημειώσεις", notesRect.left + TILE_PADDING_H, shareTextBaselineFromTop(ny, notesHeaderPaint), notesHeaderPaint)
                ny += shareTextLineHeight(notesHeaderPaint) + 18f

                noteLayouts.forEachIndexed { index, layout ->
                    drawShareStaticLayout(canvas, layout, notesRect.left + TILE_PADDING_H, ny)
                    ny += layout.height
                    if (index < noteLayouts.lastIndex) {
                        ny += 14f
                    }
                }
                if (model.overflowNotesCount > 0) {
                    ny += 14f
                    val moreText = if (model.overflowNotesCount == 1) {
                        "+1 ακόμη σημείωση"
                    } else {
                        "+${model.overflowNotesCount} ακόμη σημειώσεις"
                    }
                    canvas.drawText(moreText, notesRect.left + TILE_PADDING_H, shareTextBaselineFromTop(ny, noteOverflowPaint), noteOverflowPaint)
                }
            }
        } finally {
            if (logoBitmap != null && !logoBitmap.isRecycled) {
                logoBitmap.recycle()
            }
        }

        return bitmap
    }

    private fun drawMetricTile(
        canvas: Canvas,
        rect: RectF,
        containerColor: Int,
        label: String,
        value: String,
        labelPaint: TextPaint,
        valuePaint: TextPaint,
        subtitleLayout: StaticLayout? = null,
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = containerColor
        }
        canvas.drawRoundRect(rect, TILE_CORNER_RADIUS, TILE_CORNER_RADIUS, fillPaint)

        val x = rect.left + TILE_PADDING_H
        var y = rect.top + TILE_PADDING_V
        canvas.drawText(label, x, shareTextBaselineFromTop(y, labelPaint), labelPaint)
        y += shareTextLineHeight(labelPaint) + 10f
        canvas.drawText(value, x, shareTextBaselineFromTop(y, valuePaint), valuePaint)
        if (subtitleLayout != null) {
            y += shareTextLineHeight(valuePaint) + 8f
            drawShareStaticLayout(canvas, subtitleLayout, x, y)
        }
    }
}
