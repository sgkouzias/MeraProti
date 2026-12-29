package com.dayone.app.ui.util

import com.dayone.app.domain.formatter.DATE_NUMERIC_FORMATTER
import com.dayone.app.domain.formatter.DAY_MONTH_SHORT_FORMATTER
import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.formatter.StoolGapFormatter
import com.dayone.app.domain.formatter.SupplementKpiFormatter
import com.dayone.app.domain.formatter.formatTimeMinutes as formatDomainTimeMinutes
import com.dayone.app.domain.formatter.formatWeightGramsAndKg as formatDomainWeightGramsAndKg
import com.dayone.app.domain.formatter.formatWeightGramsCompact as formatDomainWeightGramsCompact
import com.dayone.app.domain.formatter.formatWeightKg as formatDomainWeightKg
import com.dayone.app.domain.formatter.formatWeightKgCompact as formatDomainWeightKgCompact
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.HeightDeltaSummary
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.HeightJumpWarning
import com.dayone.app.domain.validation.ValidationError
import java.time.LocalDate
import java.time.YearMonth

/**
 * UI-layer Greek formatting helpers for dates, weights, supplement KPIs, chart labels, and
 * validation messages.
 */
object GreekFormatters {

    private val nominativeMonths = listOf(
        "Ιανουάριος",
        "Φεβρουάριος",
        "Μάρτιος",
        "Απρίλιος",
        "Μάιος",
        "Ιούνιος",
        "Ιούλιος",
        "Αύγουστος",
        "Σεπτέμβριος",
        "Οκτώβριος",
        "Νοέμβριος",
        "Δεκέμβριος",
    )

    private val genitiveMonths = listOf(
        "Ιανουαρίου",
        "Φεβρουαρίου",
        "Μαρτίου",
        "Απριλίου",
        "Μαΐου",
        "Ιουνίου",
        "Ιουλίου",
        "Αυγούστου",
        "Σεπτεμβρίου",
        "Οκτωβρίου",
        "Νοεμβρίου",
        "Δεκεμβρίου",
    )

    val weekdayShortHeaders: List<String> = listOf("Δευ", "Τρι", "Τετ", "Πεμ", "Παρ", "Σαβ", "Κυρ")

    /** Formats [yearMonth] in Greek nominative case (e.g. `Δεκέμβριος 2026`). */
    fun formatMonthYear(yearMonth: YearMonth): String =
        "${nominativeMonths[yearMonth.monthValue - 1]} ${yearMonth.year}"

    /** Formats [date] with Greek genitive month name (e.g. `18 Δεκεμβρίου 2026`). */
    fun formatFullDate(date: LocalDate): String =
        "${date.dayOfMonth} ${genitiveMonths[date.monthValue - 1]} ${date.year}"

    /** Formats [date] as `dd/MM/yyyy` using the shared immutable [DATE_NUMERIC_FORMATTER]. */
    fun formatShortDate(date: LocalDate): String = date.format(DATE_NUMERIC_FORMATTER)

    /** Formats [date] as `dd/MM` using the shared immutable [DAY_MONTH_SHORT_FORMATTER]. */
    fun formatDayMonth(date: LocalDate): String = date.format(DAY_MONTH_SHORT_FORMATTER)

    /** Formats a date range compactly, omitting the start year when both dates fall in the same year. */
    fun formatDateRange(
        startDate: LocalDate,
        endDate: LocalDate,
        separator: String = "–",
    ): String = if (startDate.year != endDate.year) {
        "${formatShortDate(startDate)}$separator${formatShortDate(endDate)}"
    } else {
        "${formatDayMonth(startDate)}$separator${formatShortDate(endDate)}"
    }

    fun formatTimeMinutes(minutesOfDay: Int): String = formatDomainTimeMinutes(minutesOfDay)

    fun formatWeightGramsAndKg(grams: Float): String = formatDomainWeightGramsAndKg(grams)

    fun formatWeightKg(grams: Float): String = formatDomainWeightKg(grams)

    fun formatWeightKgCompact(grams: Float): String = formatDomainWeightKgCompact(grams)

    fun formatWeightGramsCompact(grams: Float): String = formatDomainWeightGramsCompact(grams)

    fun formatHeight(heightMm: Int): String = HeightFormatter.formatHeight(heightMm)

    fun formatHeightSignedDelta(deltaMm: Int): String = HeightFormatter.formatSignedDelta(deltaMm)

    fun formatHeightDeltaCompact(delta: HeightDeltaSummary): String = HeightFormatter.formatDeltaCompact(delta)

    fun formatStoolGapWarning(daysSince: Int): String? = StoolGapFormatter.formatDaysWithoutStool(daysSince)

    fun formatHeightJumpWarning(warning: HeightJumpWarning): String {
        val signedDelta = HeightFormatter.formatSignedDelta(warning.deltaMm)
        val prevValue = HeightFormatter.formatHeight(warning.previousHeightMm)
        val prevDate = formatShortDate(warning.previousDate)
        return if (warning.deltaMm < 0) {
            "Προσοχή: απότομη μείωση ύψους ($signedDelta σε σχέση με $prevValue στις $prevDate). Ελέγξτε αν είναι σκόπιμη πριν την αποθήκευση."
        } else {
            "Προσοχή: μεγάλο άλμα ύψους ($signedDelta σε σχέση με $prevValue στις $prevDate). Μπορείτε να αποθηκεύσετε αν είναι σωστή η μέτρηση."
        }
    }

    fun formatSupplementPerFeeding(mlPerFeeding: Float): String =
        SupplementKpiFormatter.formatWithUnit(mlPerFeeding)

    fun formatSupplementPerFeedingCompact(mlPerFeeding: Float): String =
        SupplementKpiFormatter.formatCompact(mlPerFeeding)

    fun formatSupplementPerFeedingCalendarCell(mlPerFeeding: Float): String =
        SupplementKpiFormatter.formatCalendarCell(mlPerFeeding)

    fun formatSupplementPerFeedingInlineSummary(mlPerFeeding: Float): String =
        SupplementKpiFormatter.formatInlineSummary(mlPerFeeding)

    fun feedingTypeLabel(type: FeedingType): String = when (type) {
        FeedingType.BREAST -> "Μητρικός"
        FeedingType.SUPPLEMENT -> "Συμπλήρωμα"
        FeedingType.MIXED -> "Μικτό"
    }

    fun metricLabel(metric: TimeSeriesMetric): String = when (metric) {
        TimeSeriesMetric.FEEDINGS -> "Θηλασμοί"
        TimeSeriesMetric.WEIGHT -> "Βάρος"
        TimeSeriesMetric.HEIGHT -> "Ύψος"
        TimeSeriesMetric.SUPPLEMENT_ML -> "Συμπλήρωμα (ml)"
        TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> "Συμπλήρωμα ανά θηλασμό"
        TimeSeriesMetric.STOOL_COUNT -> "Κενώσεις"
        TimeSeriesMetric.URINE_COUNT -> "Ουρήσεις"
    }

    fun metricFullTitle(metric: TimeSeriesMetric): String = when (metric) {
        TimeSeriesMetric.FEEDINGS -> "Αριθμός θηλασμών ανά ημέρα"
        TimeSeriesMetric.WEIGHT -> "Βάρος νεογνού (g)"
        TimeSeriesMetric.HEIGHT -> "Ύψος (μήκος)"
        TimeSeriesMetric.SUPPLEMENT_ML -> "Πρόσθετο συμπλήρωμα γάλακτος (ml)"
        TimeSeriesMetric.SUPPLEMENT_PER_FEEDING -> "Συμπλήρωμα ανά θηλασμό (ml / θηλασμό)"
        TimeSeriesMetric.STOOL_COUNT -> "Ημερήσιος αριθμός κενώσεων"
        TimeSeriesMetric.URINE_COUNT -> "Ημερήσιος αριθμός ουρήσεων"
    }

    fun rangeLabel(range: TimeSeriesRange): String = when (range) {
        TimeSeriesRange.DAYS_7 -> "7 ημ."
        TimeSeriesRange.DAYS_14 -> "14 ημ."
        TimeSeriesRange.DAYS_30 -> "30 ημ."
        TimeSeriesRange.SELECTED_MONTH -> "Μήνας"
    }

    fun validationErrorMessage(error: ValidationError): String = when (error) {
        ValidationError.NEGATIVE_URINE_COUNT ->
            "Ο αριθμός ουρήσεων δεν μπορεί να είναι αρνητικός."
        ValidationError.URINE_COUNT_TOO_HIGH ->
            "Ο αριθμός ουρήσεων δεν μπορεί να υπερβαίνει τις ${DayOneValidator.MAX_DIAPER_COUNT} ανά ημέρα."
        ValidationError.NEGATIVE_STOOL_COUNT ->
            "Ο αριθμός κενώσεων δεν μπορεί να είναι αρνητικός."
        ValidationError.STOOL_COUNT_TOO_HIGH ->
            "Ο αριθμός κενώσεων δεν μπορεί να υπερβαίνει τις ${DayOneValidator.MAX_DIAPER_COUNT} ανά ημέρα."
        ValidationError.INVALID_WEIGHT_GRAMS ->
            "Το βάρος πρέπει να είναι μεταξύ 250 g και 25.000 g (0,25 – 25 kg)."
        ValidationError.INVALID_HEIGHT_CM ->
            "Το ύψος πρέπει να είναι θετικός αριθμός σε cm."
        ValidationError.HEIGHT_OUT_OF_RANGE ->
            "Το ύψος πρέπει να είναι μεταξύ ${DayOneValidator.MIN_HEIGHT_CM} cm και ${HeightFormatter.formatHeight(DayOneValidator.MAX_HEIGHT_MM)} (${DayOneValidator.MIN_HEIGHT_CM} – ${DayOneValidator.MAX_HEIGHT_CM} cm)."
        ValidationError.NEGATIVE_SLOT_AMOUNT_ML ->
            "Τα ml του διαστήματος δεν μπορούν να είναι αρνητικά."
        ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED ->
            "Η ποσότητα σε ml δεν επιτρέπεται στον μητρικό θηλασμό."
        ValidationError.SLOT_AMOUNT_ML_TOO_HIGH ->
            "Τα ml ανά γεύμα δεν μπορούν να υπερβαίνουν τα ${DayOneValidator.MAX_SLOT_AMOUNT_ML} ml."
        ValidationError.DAILY_SUPPLEMENT_ML_TOO_HIGH ->
            "Το ημερήσιο σύνολο συμπληρώματος δεν μπορεί να υπερβαίνει τα ${DayOneValidator.MAX_DAILY_SUPPLEMENT_ML} ml."
        ValidationError.INVALID_TIME_MINUTES ->
            "Η ώρα ταΐσματος δεν είναι έγκυρη."
        ValidationError.SLOT_NOTE_TOO_LONG ->
            "Η σημείωση δεν μπορεί να υπερβαίνει τους ${DayOneValidator.MAX_SLOT_NOTE_LENGTH} χαρακτήρες."
        ValidationError.TOO_MANY_SLOTS_PER_DAY ->
            "Δεν μπορούν να καταχωρηθούν περισσότερα από ${DayOneValidator.MAX_SLOTS_PER_DAY} διαστήματα ταΐσματος την ημέρα."
        ValidationError.BABY_NAME_TOO_LONG ->
            "Το όνομα δεν μπορεί να υπερβαίνει τους ${DayOneValidator.MAX_BABY_NAME_LENGTH} χαρακτήρες."
        ValidationError.INVALID_BABY_NAME ->
            "Το όνομα περιέχει μη έγκυρους χαρακτήρες ελέγχου."
        ValidationError.BIRTH_DATE_REQUIRED ->
            "Η ημερομηνία γέννησης είναι υποχρεωτική."
        ValidationError.FUTURE_BIRTH_DATE_NOT_ALLOWED ->
            "Η ημερομηνία γέννησης δεν μπορεί να είναι μελλοντική."
        ValidationError.FUTURE_DATE_NOT_ALLOWED ->
            "Δεν επιτρέπεται καταχώρηση σε μελλοντική ημερομηνία."
        ValidationError.FUTURE_TIME_NOT_ALLOWED ->
            "Δεν επιτρέπεται καταχώρηση σε μελλοντική ώρα."
    }
}
