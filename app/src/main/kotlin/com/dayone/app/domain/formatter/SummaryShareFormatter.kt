package com.dayone.app.domain.formatter

import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.SelectedDatesSummary
import com.dayone.app.domain.model.SummaryNoteEntry
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.model.computeSupplementPerFeedingMl
import java.time.LocalDate

/** Input payload used to build a single-day shareable summary. */
data class DayShareSummaryInput(
    val babyName: String?,
    val babyGender: BabyGender? = null,
    val date: LocalDate,
    val feedingCount: Int,
    val hasBreastMilk: Boolean,
    val totalSupplementMl: Int,
    val urineCount: Int,
    val stoolCount: Int,
    val weightDisplay: WeightDisplay?,
    val weightDelta: WeightDeltaSummary?,
    val notes: List<SummaryNoteEntry> = emptyList(),
)

/** Input payload used to build a monthly/period shareable summary. */
data class PeriodShareSummaryInput(
    val babyName: String?,
    val babyGender: BabyGender? = null,
    val periodLabel: String,
    val loggedDaysCount: Int,
    val totalFeedings: Int,
    val totalSupplementMl: Int,
    val totalUrineCount: Int,
    val totalStoolCount: Int,
    val latestWeight: WeightDisplay?,
    val latestWeightDelta: WeightDeltaSummary?,
    val notes: List<SummaryNoteEntry> = emptyList(),
)

/** Input payload used to build a multi-day selected-dates shareable summary. */
data class SelectedDatesShareSummaryInput(
    val babyName: String?,
    val babyGender: BabyGender? = null,
    val summary: SelectedDatesSummary,
)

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
     * Formats a single-day summary starting with an uppercase Greek title (`ΣΥΝΟΨΗ ΗΜΕΡΑΣ ...`),
     * numeric date line, and horizontal divider.
     */
    fun formatDaySummary(input: DayShareSummaryInput): String {
        val lines = mutableListOf<String>()
        lines += formatSummaryHeaderTitle(
            prefix = "Σύνοψη ημέρας",
            babyName = input.babyName,
            babyGender = input.babyGender,
        )
        lines += "Ημερομηνία: ${DATE_NUMERIC_FORMATTER.format(input.date)}"
        lines += SUMMARY_DIVIDER

        val breastMilkSuffix = if (input.hasBreastMilk) " (με μητρικό γάλα)" else ""
        lines += "• Θηλασμοί: ${input.feedingCount}$breastMilkSuffix"

        val kpi = computeSupplementPerFeedingMl(input.totalSupplementMl, input.feedingCount)
        lines += formatSupplementLine(input.totalSupplementMl, kpi)

        lines += "• Πάνες: Ούρηση ${input.urineCount} • Κένωση ${input.stoolCount}"

        lines += formatWeightLine(
            weight = input.weightDisplay,
            delta = input.weightDelta,
            includeActualDate = false,
        )

        appendNotesSection(lines, input.notes, includeDate = false)

        return lines.joinToString("\n")
    }

    /**
     * Formats a compact single-day summary tailored for narrow chat bubbles (e.g. Viber/Messenger).
     *
     * Omits horizontal dividers and empty/zero fields, separates header and bullets with blank
     * lines, and keeps lines short and scannable without Markdown markup.
     */
    fun formatDaySummaryCompactChat(input: DayShareSummaryInput): String {
        val lines = mutableListOf<String>()

        val cleanName = normalizeWhitespace(input.babyName)
        lines += if (cleanName != null) {
            val genitiveName = BabyTitleFormatter.inflectGreekNameToGenitive(cleanName, input.babyGender)
            "☀️ Σύνοψη ημέρας $genitiveName"
        } else {
            "☀️ Σύνοψη ημέρας"
        }
        lines += DATE_NUMERIC_FORMATTER.format(input.date)
        lines += ""

        val metricLines = mutableListOf<String>()
        if (input.feedingCount > 0) {
            val breastMilkSuffix = if (input.hasBreastMilk) " (μητρικό)" else ""
            metricLines += "• Θηλασμοί: ${input.feedingCount}$breastMilkSuffix"
        }

        if (input.totalSupplementMl > 0) {
            val kpi = computeSupplementPerFeedingMl(input.totalSupplementMl, input.feedingCount)
            metricLines += if (kpi != null) {
                "• Συμπλήρωμα: ${input.totalSupplementMl} ml (${SupplementKpiFormatter.formatCompact(kpi)})"
            } else {
                "• Συμπλήρωμα: ${input.totalSupplementMl} ml"
            }
        }

        when {
            input.urineCount > 0 && input.stoolCount > 0 ->
                metricLines += "• Πάνες: Ούρηση ${input.urineCount} • Κένωση ${input.stoolCount}"
            input.urineCount > 0 ->
                metricLines += "• Πάνες: Ούρηση ${input.urineCount}"
            input.stoolCount > 0 ->
                metricLines += "• Πάνες: Κένωση ${input.stoolCount}"
        }

        input.weightDisplay?.let { weight ->
            if (weight.isActual) {
                metricLines += "• Βάρος: ${formatWeightGramsAndKg(weight.grams)}"
                input.weightDelta?.takeIf { it.hasAnyDelta }?.let { delta ->
                    metricLines += "  ${WeightDeltaFormatter.formatCompact(delta)}"
                }
            } else {
                val dateRef = if (weight.measuredOnDate.year == input.date.year) {
                    DAY_MONTH_SHORT_FORMATTER.format(weight.measuredOnDate)
                } else {
                    DATE_NUMERIC_FORMATTER.format(weight.measuredOnDate)
                }
                metricLines += "• Βάρος: ${formatWeightGramsCompact(weight.grams)} (από $dateRef)"
            }
        }

        if (metricLines.isEmpty()) {
            lines += "• Χωρίς καταγραφές για την ημέρα"
        } else {
            lines += metricLines
        }

        val normalizedNotes = normalizeSortedNotes(input.notes)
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
    fun formatPeriodSummary(input: PeriodShareSummaryInput): String {
        val lines = mutableListOf<String>()
        lines += formatSummaryHeaderTitle(
            prefix = "Σύνοψη μήνα",
            babyName = input.babyName,
            babyGender = input.babyGender,
        )

        lines += "Μήνας: ${input.periodLabel}"
        if (input.loggedDaysCount > 0) {
            val unit = if (input.loggedDaysCount == 1) "ημέρα" else "ημέρες"
            lines += "(${input.loggedDaysCount} $unit)"
        }
        lines += SUMMARY_DIVIDER

        lines += "• Θηλασμοί: ${input.totalFeedings}"

        val kpi = computeSupplementPerFeedingMl(input.totalSupplementMl, input.totalFeedings)
        lines += formatSupplementLine(input.totalSupplementMl, kpi)

        lines += "• Πάνες: Ούρηση ${input.totalUrineCount} • Κένωση ${input.totalStoolCount}"

        lines += formatWeightLine(
            weight = input.latestWeight,
            delta = input.latestWeightDelta,
            includeActualDate = true,
        )

        appendNotesSection(lines, input.notes, includeDate = true)

        return lines.joinToString("\n")
    }

    /**
     * Formats a compact monthly summary tailored for narrow chat bubbles (e.g. Viber/Messenger).
     *
     * Omits horizontal dividers and empty/zero fields, separates header and bullets with blank
     * lines, and keeps lines concise without Markdown markup.
     */
    fun formatPeriodSummaryCompactChat(input: PeriodShareSummaryInput): String {
        val lines = mutableListOf<String>()

        val cleanName = normalizeWhitespace(input.babyName)
        lines += if (cleanName != null) {
            val genitiveName = BabyTitleFormatter.inflectGreekNameToGenitive(cleanName, input.babyGender)
            "☀️ Σύνοψη μήνα $genitiveName"
        } else {
            "☀️ Σύνοψη μήνα"
        }
        lines += if (input.loggedDaysCount > 0) {
            val unit = if (input.loggedDaysCount == 1) "ημέρα" else "ημέρες"
            "${input.periodLabel} (${input.loggedDaysCount} $unit)"
        } else {
            input.periodLabel
        }
        lines += ""

        val periodYear = PERIOD_YEAR_REGEX.find(input.periodLabel)?.groupValues?.get(1)?.toIntOrNull()
        val metricLines = buildAggregateCompactMetricLines(
            totalFeedings = input.totalFeedings,
            totalSupplementMl = input.totalSupplementMl,
            supplementPerFeedingMl = computeSupplementPerFeedingMl(input.totalSupplementMl, input.totalFeedings),
            totalUrineCount = input.totalUrineCount,
            totalStoolCount = input.totalStoolCount,
            latestWeight = input.latestWeight,
            latestWeightDelta = input.latestWeightDelta,
            referenceYear = periodYear,
        )

        if (metricLines.isEmpty()) {
            lines += "• Χωρίς καταγραφές για τον μήνα"
        } else {
            lines += metricLines
        }

        appendDatedCompactNotes(lines, input.notes)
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
    fun formatSelectedDatesSummary(input: SelectedDatesShareSummaryInput): String {
        val summary = input.summary
        val lines = mutableListOf<String>()
        lines += formatSummaryHeaderTitle(
            prefix = "Σύνοψη επιλεγμένων ημερών",
            babyName = input.babyName,
            babyGender = input.babyGender,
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

        lines += "• Θηλασμοί: ${summary.totalFeedings}"
        lines += formatSupplementLine(summary.totalSupplementMl, summary.supplementPerFeedingMl)
        lines += "• Πάνες: Ούρηση ${summary.totalUrineCount} • Κένωση ${summary.totalStoolCount}"

        lines += formatWeightLine(
            weight = summary.latestWeight,
            delta = summary.latestWeightDelta,
            includeActualDate = true,
        )

        appendNotesSection(lines, summary.notes, includeDate = true)

        return lines.joinToString("\n")
    }

    /**
     * Formats a compact multi-day selected-dates summary tailored for narrow chat bubbles.
     *
     * Omits horizontal dividers and empty/zero fields, separates header and bullets with blank
     * lines, and keeps lines concise without Markdown markup.
     */
    fun formatSelectedDatesSummaryCompactChat(input: SelectedDatesShareSummaryInput): String {
        val summary = input.summary
        val lines = mutableListOf<String>()

        val cleanName = normalizeWhitespace(input.babyName)
        lines += if (cleanName != null) {
            val genitiveName = BabyTitleFormatter.inflectGreekNameToGenitive(cleanName, input.babyGender)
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
            totalSupplementMl = summary.totalSupplementMl,
            supplementPerFeedingMl = summary.supplementPerFeedingMl,
            totalUrineCount = summary.totalUrineCount,
            totalStoolCount = summary.totalStoolCount,
            latestWeight = summary.latestWeight,
            latestWeightDelta = summary.latestWeightDelta,
            referenceYear = if (spansMultipleYears) null else sortedSelected.lastOrNull()?.year,
        )

        if (metricLines.isEmpty()) {
            lines += "• Χωρίς καταγραφές για τις επιλεγμένες ημέρες"
        } else {
            lines += metricLines
        }

        appendDatedCompactNotes(lines, summary.notes)
        return lines.joinToString("\n")
    }

    private fun buildAggregateCompactMetricLines(
        totalFeedings: Int,
        totalSupplementMl: Int,
        supplementPerFeedingMl: Float?,
        totalUrineCount: Int,
        totalStoolCount: Int,
        latestWeight: WeightDisplay?,
        latestWeightDelta: WeightDeltaSummary?,
        referenceYear: Int?,
    ): List<String> {
        val metricLines = mutableListOf<String>()
        if (totalFeedings > 0) {
            metricLines += "• Θηλασμοί: $totalFeedings"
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
