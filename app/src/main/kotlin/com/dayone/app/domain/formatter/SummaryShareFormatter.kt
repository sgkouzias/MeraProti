package com.dayone.app.domain.formatter

import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.HeightDeltaSummary
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.SelectedDatesSummary
import com.dayone.app.domain.model.SummaryNoteEntry
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.computeSupplementPerFeedingMl
import java.time.LocalDate

/** Privacy controls for excluding identifying or free-text details from shared summaries. */
data class SummarySharePrivacyOptions(
    val includeBabyName: Boolean = true,
    val includeNotes: Boolean = true,
)

/** Input payload used to build a single-day shareable summary. */
data class DayShareSummaryInput(
    val babyName: String?,
    val babyGender: BabyGender? = null,
    val date: LocalDate,
    val feedingCount: Int,
    val mixedFeedingCount: Int = 0,
    val feedingBreakdown: FeedingBreakdown = FeedingBreakdown(mixed = mixedFeedingCount),
    val hasBreastMilk: Boolean = false,
    val totalSupplementMl: Int,
    val urineCount: Int,
    val stoolCount: Int,
    val weightDisplay: WeightDisplay?,
    val weightDelta: WeightDeltaSummary?,
    val notes: List<SummaryNoteEntry> = emptyList(),
    val ageLabel: String? = null,
    val isBeforeBirthDate: Boolean = false,
    val heightDisplay: HeightDisplay? = null,
    val heightDelta: HeightDeltaSummary? = null,
) {
    fun applyPrivacy(options: SummarySharePrivacyOptions): DayShareSummaryInput =
        if (options.includeBabyName && options.includeNotes) {
            this
        } else {
            copy(
                babyName = if (options.includeBabyName) babyName else null,
                babyGender = if (options.includeBabyName) babyGender else null,
                notes = if (options.includeNotes) notes else emptyList(),
            )
        }
}

/** Input payload used to build a monthly/period shareable summary. */
data class PeriodShareSummaryInput(
    val babyName: String?,
    val babyGender: BabyGender? = null,
    val periodLabel: String,
    val loggedDaysCount: Int,
    val totalFeedings: Int,
    val totalMixedFeedings: Int = 0,
    val feedingBreakdown: FeedingBreakdown = FeedingBreakdown(mixed = totalMixedFeedings),
    val totalSupplementMl: Int,
    val totalUrineCount: Int,
    val totalStoolCount: Int,
    val latestWeight: WeightDisplay?,
    val latestWeightDelta: WeightDeltaSummary?,
    val notes: List<SummaryNoteEntry> = emptyList(),
    val ageLabel: String? = null,
    val isCurrentMonthAge: Boolean = false,
    val latestHeight: HeightDisplay? = null,
    val latestHeightDelta: HeightDeltaSummary? = null,
) {
    fun applyPrivacy(options: SummarySharePrivacyOptions): PeriodShareSummaryInput =
        if (options.includeBabyName && options.includeNotes) {
            this
        } else {
            copy(
                babyName = if (options.includeBabyName) babyName else null,
                babyGender = if (options.includeBabyName) babyGender else null,
                notes = if (options.includeNotes) notes else emptyList(),
            )
        }
}

/** Input payload used to build a multi-day selected-dates shareable summary. */
data class SelectedDatesShareSummaryInput(
    val babyName: String?,
    val babyGender: BabyGender? = null,
    val summary: SelectedDatesSummary,
) {
    fun applyPrivacy(options: SummarySharePrivacyOptions): SelectedDatesShareSummaryInput =
        if (options.includeBabyName && options.includeNotes) {
            this
        } else {
            copy(
                babyName = if (options.includeBabyName) babyName else null,
                babyGender = if (options.includeBabyName) babyGender else null,
                summary = if (options.includeNotes) summary else summary.copy(notes = emptyList()),
            )
        }
}

/**
 * Formats factual Greek plain-text summaries for clipboard copying and `Intent.ACTION_SEND` sharing.
 *
 * Outputs clean plain text without Markdown syntax (no `*` markers) so headers, dividers, bullet
 * items, and chronological notes render consistently across messaging, email, and note apps.
 */
object SummaryShareFormatter {

    internal const val SUMMARY_DIVIDER = "────────────────────"
    private val PERIOD_YEAR_REGEX = Regex("\\b(\\d{4})\\b")

    /**
     * Single source of truth for the feedings summary line across Day, Month, and Selected Dates:
     * - without breakdown -> `Θηλασμοί: {total}`
     * - with breakdown -> `Θηλασμοί: {total} (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)`
     */
    fun formatFeedingsSummaryLine(
        total: Int,
        breakdown: FeedingBreakdown = FeedingBreakdown.EMPTY,
    ): String = FeedingBreakdownFormatter.formatFullGreekSummary(total, breakdown)

    /**
     * Formats a single-day summary starting with an uppercase Greek title (`ΣΥΝΟΨΗ ΗΜΕΡΑΣ ...`),
     * numeric date line, and horizontal divider.
     */
    fun formatDaySummary(
        input: DayShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): String {
        val effective = input.applyPrivacy(privacyOptions)
        val lines = mutableListOf<String>()
        lines += formatSummaryHeaderTitle(
            prefix = "Σύνοψη ημέρας",
            babyName = effective.babyName,
            babyGender = effective.babyGender,
        )
        lines += "Ημερομηνία: ${DATE_NUMERIC_FORMATTER.format(effective.date)}"
        lines += SUMMARY_DIVIDER

        when {
            effective.ageLabel != null -> lines += "• Ηλικία: ${effective.ageLabel}"
            effective.isBeforeBirthDate -> lines += "• Ηλικία: —"
        }

        lines += "• ${formatFeedingsSummaryLine(effective.feedingCount, effective.feedingBreakdown)}"

        val kpi = computeSupplementPerFeedingMl(effective.totalSupplementMl, effective.feedingCount)
        lines += formatSupplementLine(effective.totalSupplementMl, kpi)

        lines += "• Πάνες: Ούρηση ${effective.urineCount} • Κένωση ${effective.stoolCount}"

        lines += formatWeightLine(
            weight = effective.weightDisplay,
            delta = effective.weightDelta,
            includeActualDate = false,
        )

        formatHeightLine(
            height = effective.heightDisplay,
            delta = effective.heightDelta,
            includeActualDate = false,
        )?.let { lines += it }

        appendNotesSection(lines, effective.notes, includeDate = false)

        return lines.joinToString("\n")
    }

    /**
     * Formats a compact single-day summary tailored for narrow chat bubbles (e.g. Viber/Messenger).
     *
     * Omits horizontal dividers and empty/zero fields, separates header and bullets with blank
     * lines, and keeps lines short and scannable without Markdown markup.
     */
    fun formatDaySummaryCompactChat(
        input: DayShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): String {
        val effective = input.applyPrivacy(privacyOptions)
        val lines = mutableListOf<String>()

        val cleanName = normalizeWhitespace(effective.babyName)
        lines += if (cleanName != null) {
            val genitiveName = BabyTitleFormatter.inflectGreekNameToGenitive(cleanName, effective.babyGender)
            "☀️ Σύνοψη ημέρας $genitiveName"
        } else {
            "☀️ Σύνοψη ημέρας"
        }
        lines += DATE_NUMERIC_FORMATTER.format(effective.date)
        lines += ""

        val metricLines = mutableListOf<String>()
        if (effective.ageLabel != null) {
            metricLines += "• Ηλικία: ${effective.ageLabel}"
        }
        if (effective.feedingCount > 0) {
            metricLines += "• ${formatFeedingsSummaryLine(effective.feedingCount, effective.feedingBreakdown)}"
        }

        if (effective.totalSupplementMl > 0) {
            val kpi = computeSupplementPerFeedingMl(effective.totalSupplementMl, effective.feedingCount)
            metricLines += if (kpi != null) {
                "• Συμπλήρωμα: ${effective.totalSupplementMl} ml (${SupplementKpiFormatter.formatCompact(kpi)})"
            } else {
                "• Συμπλήρωμα: ${effective.totalSupplementMl} ml"
            }
        }

        when {
            effective.urineCount > 0 && effective.stoolCount > 0 ->
                metricLines += "• Πάνες: Ούρηση ${effective.urineCount} • Κένωση ${effective.stoolCount}"
            effective.urineCount > 0 ->
                metricLines += "• Πάνες: Ούρηση ${effective.urineCount}"
            effective.stoolCount > 0 ->
                metricLines += "• Πάνες: Κένωση ${effective.stoolCount}"
        }

        effective.weightDisplay?.let { weight ->
            if (weight.isActual) {
                metricLines += "• Βάρος: ${formatWeightGramsAndKg(weight.grams)}"
                effective.weightDelta?.takeIf { it.hasAnyDelta }?.let { delta ->
                    metricLines += "  ${WeightDeltaFormatter.formatCompact(delta)}"
                }
            } else {
                val dateRef = if (weight.measuredOnDate.year == effective.date.year) {
                    DAY_MONTH_SHORT_FORMATTER.format(weight.measuredOnDate)
                } else {
                    DATE_NUMERIC_FORMATTER.format(weight.measuredOnDate)
                }
                metricLines += "• Βάρος: ${formatWeightGramsCompact(weight.grams)} (από $dateRef)"
            }
        }

        effective.heightDisplay?.let { height ->
            val formattedHeight = HeightFormatter.formatHeight(height.heightMm)
            if (height.isActual) {
                metricLines += "• Ύψος: $formattedHeight"
                effective.heightDelta?.takeIf { it.hasAnyDelta }?.let { delta ->
                    metricLines += "  ${HeightFormatter.formatDeltaCompact(delta)}"
                }
            } else {
                val dateRef = if (height.measuredOnDate.year == effective.date.year) {
                    DAY_MONTH_SHORT_FORMATTER.format(height.measuredOnDate)
                } else {
                    DATE_NUMERIC_FORMATTER.format(height.measuredOnDate)
                }
                metricLines += "• Ύψος: $formattedHeight (από $dateRef)"
            }
        }

        if (metricLines.isEmpty()) {
            lines += "• Χωρίς καταγραφές για την ημέρα"
        } else {
            lines += metricLines
        }

        val normalizedNotes = normalizeSortedNotes(effective.notes)
        if (normalizedNotes.isNotEmpty()) {
            lines += ""
            lines += "Σημειώσεις:"
            for (entry in normalizedNotes) {
                val timeText = formatTimeMinutes(entry.timeMinutesOfDay)
                lines += "• $timeText — ${entry.note}"
            }
        }

        return lines.joinToString("\n")
    }

    /**
     * Formats a monthly summary using a clean 3-line header (`ΣΥΝΟΨΗ ΜΗΝΑ ...`, `Μήνας: ...`,
     * and optional `(N ημέρα/ημέρες)` on its own line) followed by [SUMMARY_DIVIDER] so the day
     * count never wraps mid-phrase on narrow viewports.
     */
    fun formatPeriodSummary(
        input: PeriodShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): String {
        val effective = input.applyPrivacy(privacyOptions)
        val lines = mutableListOf<String>()
        lines += formatSummaryHeaderTitle(
            prefix = "Σύνοψη μήνα",
            babyName = effective.babyName,
            babyGender = effective.babyGender,
        )

        lines += "Μήνας: ${effective.periodLabel}"
        if (effective.loggedDaysCount > 0) {
            val unit = if (effective.loggedDaysCount == 1) "ημέρα" else "ημέρες"
            lines += "(${effective.loggedDaysCount} $unit)"
        }
        lines += SUMMARY_DIVIDER

        if (effective.ageLabel != null) {
            val agePrefix = if (effective.isCurrentMonthAge) "Ηλικία σήμερα" else "Ηλικία"
            lines += "• $agePrefix: ${effective.ageLabel}"
        }

        lines += "• ${formatFeedingsSummaryLine(effective.totalFeedings, effective.feedingBreakdown)}"

        val kpi = computeSupplementPerFeedingMl(effective.totalSupplementMl, effective.totalFeedings)
        lines += formatSupplementLine(effective.totalSupplementMl, kpi)

        lines += "• Πάνες: Ούρηση ${effective.totalUrineCount} • Κένωση ${effective.totalStoolCount}"

        lines += formatWeightLine(
            weight = effective.latestWeight,
            delta = effective.latestWeightDelta,
            includeActualDate = true,
        )

        formatHeightLine(
            height = effective.latestHeight,
            delta = effective.latestHeightDelta,
            includeActualDate = true,
        )?.let { lines += it }

        appendNotesSection(lines, effective.notes, includeDate = true)

        return lines.joinToString("\n")
    }

    /**
     * Formats a compact monthly summary tailored for narrow chat bubbles (e.g. Viber/Messenger).
     *
     * Omits horizontal dividers and empty/zero fields, separates header and bullets with blank
     * lines, and keeps lines concise without Markdown markup.
     */
    fun formatPeriodSummaryCompactChat(
        input: PeriodShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): String {
        val effective = input.applyPrivacy(privacyOptions)
        val lines = mutableListOf<String>()

        val cleanName = normalizeWhitespace(effective.babyName)
        lines += if (cleanName != null) {
            val genitiveName = BabyTitleFormatter.inflectGreekNameToGenitive(cleanName, effective.babyGender)
            "☀️ Σύνοψη μήνα $genitiveName"
        } else {
            "☀️ Σύνοψη μήνα"
        }
        lines += if (effective.loggedDaysCount > 0) {
            val unit = if (effective.loggedDaysCount == 1) "ημέρα" else "ημέρες"
            "${effective.periodLabel} (${effective.loggedDaysCount} $unit)"
        } else {
            effective.periodLabel
        }
        lines += ""

        val periodYear = PERIOD_YEAR_REGEX.find(effective.periodLabel)?.groupValues?.get(1)?.toIntOrNull()
        val metricLines = buildAggregateCompactMetricLines(
            totalFeedings = effective.totalFeedings,
            feedingBreakdown = effective.feedingBreakdown,
            totalSupplementMl = effective.totalSupplementMl,
            supplementPerFeedingMl = computeSupplementPerFeedingMl(effective.totalSupplementMl, effective.totalFeedings),
            totalUrineCount = effective.totalUrineCount,
            totalStoolCount = effective.totalStoolCount,
            latestWeight = effective.latestWeight,
            latestWeightDelta = effective.latestWeightDelta,
            latestHeight = effective.latestHeight,
            latestHeightDelta = effective.latestHeightDelta,
            referenceYear = periodYear,
        )

        if (metricLines.isEmpty()) {
            if (effective.ageLabel != null) {
                val agePrefix = if (effective.isCurrentMonthAge) "Ηλικία σήμερα" else "Ηλικία"
                lines += "• $agePrefix: ${effective.ageLabel}"
            }
            lines += "• Χωρίς καταγραφές για τον μήνα"
        } else {
            if (effective.ageLabel != null) {
                val agePrefix = if (effective.isCurrentMonthAge) "Ηλικία σήμερα" else "Ηλικία"
                lines += "• $agePrefix: ${effective.ageLabel}"
            }
            lines += metricLines
        }

        appendDatedCompactNotes(lines, effective.notes)
        return lines.joinToString("\n")
    }

    /**
     * Formats [dates] into a compact Greek label, merging contiguous day runs into ranges and
     * omitting repeated year suffixes when all dates fall within the same year.
     */
    fun formatSelectedDatesLabel(dates: Collection<LocalDate>): String {
        val sorted = dates.distinct().sorted()
        if (sorted.isEmpty()) return ""
        if (sorted.size == 1) return DATE_NUMERIC_FORMATTER.format(sorted.first())

        val runs = mutableListOf<Pair<LocalDate, LocalDate>>()
        var runStart = sorted.first()
        var runEnd = sorted.first()
        for (i in 1 until sorted.size) {
            val current = sorted[i]
            if (runEnd.plusDays(1) == current) {
                runEnd = current
            } else {
                runs += runStart to runEnd
                runStart = current
                runEnd = current
            }
        }
        runs += runStart to runEnd

        val sameYear = sorted.first().year == sorted.last().year
        if (runs.size == 1) {
            val (start, end) = runs.first()
            return if (sameYear) {
                "${DAY_MONTH_SHORT_FORMATTER.format(start)} – ${DATE_NUMERIC_FORMATTER.format(end)}"
            } else {
                "${DATE_NUMERIC_FORMATTER.format(start)} – ${DATE_NUMERIC_FORMATTER.format(end)}"
            }
        }

        return if (sameYear) {
            val parts = runs.joinToString(", ") { (s, e) ->
                if (s == e) {
                    DAY_MONTH_SHORT_FORMATTER.format(s)
                } else {
                    "${DAY_MONTH_SHORT_FORMATTER.format(s)}–${DAY_MONTH_SHORT_FORMATTER.format(e)}"
                }
            }
            "$parts (${sorted.first().year})"
        } else {
            runs.joinToString(", ") { (s, e) ->
                if (s == e) {
                    DATE_NUMERIC_FORMATTER.format(s)
                } else {
                    "${DATE_NUMERIC_FORMATTER.format(s)}–${DATE_NUMERIC_FORMATTER.format(e)}"
                }
            }
        }
    }

    /**
     * Formats a multi-day selection summary aligned with the daily and monthly header structure.
     */
    fun formatSelectedDatesSummary(
        input: SelectedDatesShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): String {
        val effective = input.applyPrivacy(privacyOptions)
        val summary = effective.summary
        val lines = mutableListOf<String>()
        lines += formatSummaryHeaderTitle(
            prefix = "Σύνοψη επιλεγμένων ημερών",
            babyName = effective.babyName,
            babyGender = effective.babyGender,
        )

        val datesLabel = formatSelectedDatesLabel(summary.selectedDates)
        val selectedUnit = if (summary.selectedDaysCount == 1) "ημέρα" else "ημέρες"
        val daysSuffix = when {
            summary.selectedDaysCount <= 0 -> ""
            summary.loggedDaysCount == summary.selectedDaysCount ->
                " (${summary.selectedDaysCount} $selectedUnit)"
            summary.loggedDaysCount == 0 ->
                " (${summary.selectedDaysCount} $selectedUnit • χωρίς καταγραφές)"
            else ->
                " (${summary.selectedDaysCount} $selectedUnit • ${summary.loggedDaysCount} με καταγραφή)"
        }
        lines += "Ημερομηνίες: $datesLabel$daysSuffix"
        lines += SUMMARY_DIVIDER

        if (summary.ageRangeLabel != null) {
            lines += "• Ηλικία: ${summary.ageRangeLabel}"
        }

        lines += "• ${formatFeedingsSummaryLine(summary.totalFeedings, summary.feedingBreakdown)}"
        lines += formatSupplementLine(summary.totalSupplementMl, summary.supplementPerFeedingMl)
        lines += "• Πάνες: Ούρηση ${summary.totalUrineCount} • Κένωση ${summary.totalStoolCount}"

        lines += formatWeightLine(
            weight = summary.latestWeight,
            delta = summary.latestWeightDelta,
            includeActualDate = true,
        )

        formatHeightLine(
            height = summary.latestHeight,
            delta = summary.latestHeightDelta,
            includeActualDate = true,
        )?.let { lines += it }

        appendNotesSection(lines, summary.notes, includeDate = true)

        return lines.joinToString("\n")
    }

    /**
     * Formats a compact multi-day selected-dates summary tailored for narrow chat bubbles.
     *
     * Omits horizontal dividers and empty/zero fields, separates header and bullets with blank
     * lines, and keeps lines concise without Markdown markup.
     */
    fun formatSelectedDatesSummaryCompactChat(
        input: SelectedDatesShareSummaryInput,
        privacyOptions: SummarySharePrivacyOptions = SummarySharePrivacyOptions(),
    ): String {
        val effective = input.applyPrivacy(privacyOptions)
        val summary = effective.summary
        val lines = mutableListOf<String>()

        val cleanName = normalizeWhitespace(effective.babyName)
        lines += if (cleanName != null) {
            val genitiveName = BabyTitleFormatter.inflectGreekNameToGenitive(cleanName, effective.babyGender)
            "☀️ Σύνοψη επιλεγμένων $genitiveName"
        } else {
            "☀️ Σύνοψη επιλεγμένων"
        }

        val datesLabel = formatSelectedDatesLabel(summary.selectedDates)
        if (datesLabel.isNotBlank()) {
            lines += datesLabel
        }
        if (summary.selectedDaysCount > 0) {
            val selectedUnit = if (summary.selectedDaysCount == 1) "ημέρα" else "ημέρες"
            lines += when {
                summary.loggedDaysCount == summary.selectedDaysCount ->
                    "${summary.selectedDaysCount} $selectedUnit"
                summary.loggedDaysCount == 0 ->
                    "${summary.selectedDaysCount} $selectedUnit • χωρίς καταγραφές"
                else ->
                    "${summary.selectedDaysCount} $selectedUnit • ${summary.loggedDaysCount} με καταγραφή"
            }
        }
        lines += ""

        val sortedSelected = summary.selectedDates.distinct().sorted()
        val spansMultipleYears = sortedSelected.isNotEmpty() &&
            sortedSelected.first().year != sortedSelected.last().year
        val metricLines = buildAggregateCompactMetricLines(
            totalFeedings = summary.totalFeedings,
            feedingBreakdown = summary.feedingBreakdown,
            totalSupplementMl = summary.totalSupplementMl,
            supplementPerFeedingMl = summary.supplementPerFeedingMl,
            totalUrineCount = summary.totalUrineCount,
            totalStoolCount = summary.totalStoolCount,
            latestWeight = summary.latestWeight,
            latestWeightDelta = summary.latestWeightDelta,
            latestHeight = summary.latestHeight,
            latestHeightDelta = summary.latestHeightDelta,
            referenceYear = if (spansMultipleYears) null else sortedSelected.lastOrNull()?.year,
        )

        if (metricLines.isEmpty()) {
            if (summary.ageRangeLabel != null) {
                lines += "• Ηλικία: ${summary.ageRangeLabel}"
            }
            lines += "• Χωρίς καταγραφές για τις επιλεγμένες ημέρες"
        } else {
            if (summary.ageRangeLabel != null) {
                lines += "• Ηλικία: ${summary.ageRangeLabel}"
            }
            lines += metricLines
        }

        appendDatedCompactNotes(lines, summary.notes)
        return lines.joinToString("\n")
    }

    private fun buildAggregateCompactMetricLines(
        totalFeedings: Int,
        feedingBreakdown: FeedingBreakdown = FeedingBreakdown.EMPTY,
        totalSupplementMl: Int,
        supplementPerFeedingMl: Float?,
        totalUrineCount: Int,
        totalStoolCount: Int,
        latestWeight: WeightDisplay?,
        latestWeightDelta: WeightDeltaSummary?,
        referenceYear: Int?,
        latestHeight: HeightDisplay? = null,
        latestHeightDelta: HeightDeltaSummary? = null,
    ): List<String> {
        val metricLines = mutableListOf<String>()
        if (totalFeedings > 0) {
            metricLines += "• ${formatFeedingsSummaryLine(totalFeedings, feedingBreakdown)}"
        }
        if (totalSupplementMl > 0) {
            metricLines += if (supplementPerFeedingMl != null) {
                "• Συμπλήρωμα: $totalSupplementMl ml (${SupplementKpiFormatter.formatCompact(supplementPerFeedingMl)})"
            } else {
                "• Συμπλήρωμα: $totalSupplementMl ml"
            }
        }
        when {
            totalUrineCount > 0 && totalStoolCount > 0 ->
                metricLines += "• Πάνες: Ούρηση $totalUrineCount • Κένωση $totalStoolCount"
            totalUrineCount > 0 ->
                metricLines += "• Πάνες: Ούρηση $totalUrineCount"
            totalStoolCount > 0 ->
                metricLines += "• Πάνες: Κένωση $totalStoolCount"
        }
        latestWeight?.let { weight ->
            val dateRef = if (referenceYear != null && weight.measuredOnDate.year == referenceYear) {
                DAY_MONTH_SHORT_FORMATTER.format(weight.measuredOnDate)
            } else {
                DATE_NUMERIC_FORMATTER.format(weight.measuredOnDate)
            }
            if (weight.isActual) {
                metricLines += "• Βάρος: ${formatWeightGramsAndKg(weight.grams)} ($dateRef)"
                latestWeightDelta?.takeIf { it.hasAnyDelta }?.let { delta ->
                    metricLines += "  ${WeightDeltaFormatter.formatCompact(delta)}"
                }
            } else {
                metricLines += "• Βάρος: ${formatWeightGramsCompact(weight.grams)} (από $dateRef)"
            }
        }
        latestHeight?.let { height ->
            val dateRef = if (referenceYear != null && height.measuredOnDate.year == referenceYear) {
                DAY_MONTH_SHORT_FORMATTER.format(height.measuredOnDate)
            } else {
                DATE_NUMERIC_FORMATTER.format(height.measuredOnDate)
            }
            val formattedHeight = HeightFormatter.formatHeight(height.heightMm)
            if (height.isActual) {
                metricLines += "• Ύψος: $formattedHeight ($dateRef)"
                latestHeightDelta?.takeIf { it.hasAnyDelta }?.let { delta ->
                    metricLines += "  ${HeightFormatter.formatDeltaCompact(delta)}"
                }
            } else {
                metricLines += "• Ύψος: $formattedHeight (από $dateRef)"
            }
        }
        return metricLines
    }

    private fun appendDatedCompactNotes(
        lines: MutableList<String>,
        notes: List<SummaryNoteEntry>,
    ) {
        val normalizedNotes = normalizeSortedNotes(notes)
        if (normalizedNotes.isEmpty()) return

        val spansMultipleYears = normalizedNotes.first().date.year != normalizedNotes.last().date.year
        lines += ""
        lines += "Σημειώσεις:"
        for (entry in normalizedNotes) {
            val dateText = if (spansMultipleYears) {
                DATE_NUMERIC_FORMATTER.format(entry.date)
            } else {
                DAY_MONTH_SHORT_FORMATTER.format(entry.date)
            }
            val timeText = formatTimeMinutes(entry.timeMinutesOfDay)
            lines += "• $dateText $timeText — ${entry.note}"
        }
    }

    private fun formatSummaryHeaderTitle(
        prefix: String,
        babyName: String?,
        babyGender: BabyGender?,
    ): String {
        val cleanName = normalizeWhitespace(babyName)
        val rawTitle = if (cleanName != null) {
            val genitiveName = BabyTitleFormatter.inflectGreekNameToGenitive(cleanName, babyGender)
            "$prefix $genitiveName"
        } else {
            prefix
        }
        return rawTitle.toGreekUppercase()
    }

    private fun formatSupplementLine(totalSupplementMl: Int, kpi: Float?): String =
        if (kpi != null) {
            "• Συμπλήρωμα: $totalSupplementMl ml (${SupplementKpiFormatter.formatCompact(kpi)})"
        } else {
            "• Συμπλήρωμα: $totalSupplementMl ml"
        }

    private fun formatWeightLine(
        weight: WeightDisplay?,
        delta: WeightDeltaSummary?,
        includeActualDate: Boolean,
    ): String {
        if (weight == null) {
            return "• Βάρος: Δεν έχει καταχωρηθεί"
        }
        val gramsAndKg = formatWeightGramsAndKg(weight.grams)
        return if (weight.isActual) {
            val datePart = if (includeActualDate) " (${DATE_NUMERIC_FORMATTER.format(weight.measuredOnDate)})" else ""
            val deltaPart = delta?.takeIf { it.hasAnyDelta }
                ?.let { " (${WeightDeltaFormatter.formatCompact(it)})" }
                .orEmpty()
            "• Βάρος: $gramsAndKg — πραγματική ζύγιση$datePart$deltaPart"
        } else {
            "• Βάρος: $gramsAndKg — από προηγούμενη ζύγιση (${DATE_NUMERIC_FORMATTER.format(weight.measuredOnDate)})"
        }
    }

    private fun formatHeightLine(
        height: HeightDisplay?,
        delta: HeightDeltaSummary?,
        includeActualDate: Boolean,
    ): String? {
        if (height == null) return null
        val formattedHeight = HeightFormatter.formatHeight(height.heightMm)
        return if (height.isActual) {
            val datePart = if (includeActualDate) " (${DATE_NUMERIC_FORMATTER.format(height.measuredOnDate)})" else ""
            val deltaPart = delta?.takeIf { it.hasAnyDelta }
                ?.let { " (${HeightFormatter.formatDeltaCompact(it)})" }
                .orEmpty()
            "• Ύψος: $formattedHeight — πραγματική μέτρηση$datePart$deltaPart"
        } else {
            "• Ύψος: $formattedHeight — από προηγούμενη μέτρηση (${DATE_NUMERIC_FORMATTER.format(height.measuredOnDate)})"
        }
    }

    /** Normalizes whitespace, drops blank entries, and sorts notes chronologically. */
    internal fun normalizeSortedNotes(notes: List<SummaryNoteEntry>): List<SummaryNoteEntry> =
        notes
            .mapIndexedNotNull { originalIndex, entry ->
                val cleaned = normalizeWhitespace(entry.note) ?: return@mapIndexedNotNull null
                originalIndex to entry.copy(
                    timeMinutesOfDay = entry.timeMinutesOfDay.coerceIn(0, 1439),
                    note = cleaned,
                )
            }
            .sortedWith(
                compareBy<Pair<Int, SummaryNoteEntry>>(
                    { it.second.date },
                    { it.second.timeMinutesOfDay },
                    { it.second.orderIndex },
                    { it.first },
                ),
            )
            .map { it.second }

    private fun appendNotesSection(
        lines: MutableList<String>,
        notes: List<SummaryNoteEntry>,
        includeDate: Boolean,
    ) {
        val normalized = normalizeSortedNotes(notes)

        if (normalized.isEmpty()) return

        val spansMultipleYears = includeDate &&
            normalized.first().date.year != normalized.last().date.year

        lines += ""
        lines += "Σημειώσεις:"
        for (entry in normalized) {
            val timeText = formatTimeMinutes(entry.timeMinutesOfDay)
            lines += if (includeDate) {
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
    }
}
