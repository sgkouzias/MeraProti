package com.dayone.app.domain.model

import java.time.LocalDate

enum class BabyGender {
    BOY,
    GIRL,
}

/**
 * Stored profile for the baby, used for personalized calendar titles, DayOne badge detection,
 * and optional historical record alerts.
 */
data class BabyProfile(
    val name: String = "",
    val gender: BabyGender? = null,
    val birthDate: LocalDate? = null,
    val isOnboardingCompleted: Boolean = false,
    val photoPath: String? = null,
    val recordAlertsEnabled: Boolean = true,
)

enum class FeedingType {
    BREAST,
    SUPPLEMENT,
    MIXED,
}

/**
 * Returns whether supplement volume (`ml`) is permitted for this [FeedingType].
 * Exclusive breastfeeding ([FeedingType.BREAST]) never carries an `ml` value.
 */
val FeedingType.allowsSupplementMl: Boolean
    get() = this != FeedingType.BREAST

/**
 * Three-way feeding breakdown derived from [FeedingSlot] entries using the app's single
 * [FeedingType] classification (`BREAST`, `SUPPLEMENT`, `MIXED`).
 */
data class FeedingBreakdown(
    val breastOnly: Int = 0,
    val formulaOnly: Int = 0,
    val mixed: Int = 0,
) {
    val safeBreastOnly: Int
        get() = breastOnly.coerceAtLeast(0)

    val safeFormulaOnly: Int
        get() = formulaOnly.coerceAtLeast(0)

    val safeMixed: Int
        get() = mixed.coerceAtLeast(0)

    val total: Int
        get() = safeBreastOnly + safeFormulaOnly + safeMixed

    val hasAnyBreakdown: Boolean
        get() = total > 0

    operator fun plus(other: FeedingBreakdown): FeedingBreakdown = FeedingBreakdown(
        breastOnly = safeBreastOnly + other.safeBreastOnly,
        formulaOnly = safeFormulaOnly + other.safeFormulaOnly,
        mixed = safeMixed + other.safeMixed,
    )

    companion object {
        val EMPTY = FeedingBreakdown()

        fun fromSlots(feedingSlots: Iterable<FeedingSlot>): FeedingBreakdown {
            var breast = 0
            var formula = 0
            var mixed = 0
            for (slot in feedingSlots) {
                when (slot.feedingType) {
                    FeedingType.BREAST -> breast++
                    FeedingType.SUPPLEMENT -> formula++
                    FeedingType.MIXED -> mixed++
                }
            }
            return FeedingBreakdown(
                breastOnly = breast,
                formulaOnly = formula,
                mixed = mixed,
            )
        }

        fun fromRecords(records: Iterable<DayRecord>): FeedingBreakdown {
            var breast = 0
            var formula = 0
            var mixed = 0
            for (record in records) {
                val b = record.feedingBreakdown
                breast += b.breastOnly
                formula += b.formulaOnly
                mixed += b.mixed
            }
            return FeedingBreakdown(
                breastOnly = breast,
                formulaOnly = formula,
                mixed = mixed,
            )
        }
    }
}

/** Single non-zero feeding category count for icon-based calendar breakdown display. */
data class FeedingBreakdownItem(
    val type: FeedingType,
    val count: Int,
)

/** Single timestamped feeding event belonging to a [DayRecord]. */
data class FeedingSlot(
    val id: Long = 0L,
    val dayDate: LocalDate,
    val timeMinutesOfDay: Int,
    val feedingType: FeedingType,
    val amountMl: Int? = null,
    val note: String = "",
    val orderIndex: Int = 0,
)

/**
 * Effective non-negative supplement volume in `ml` for this slot, always `0` for
 * [FeedingType.BREAST] even if a legacy record holds a non-null amount.
 */
val FeedingSlot.effectiveSupplementMl: Int
    get() = if (feedingType.allowsSupplementMl) (amountMl ?: 0).coerceAtLeast(0) else 0

/**
 * Returns a persistence-safe copy of this slot with trimmed [FeedingSlot.note] and
 * `amountMl = null` whenever [FeedingSlot.feedingType] is [FeedingType.BREAST].
 */
fun FeedingSlot.sanitizeForPersistence(): FeedingSlot = copy(
    amountMl = if (feedingType.allowsSupplementMl) amountMl else null,
    note = note.trim(),
)

/** Sums effective supplement `ml` across [feedingSlots], ignoring any legacy `ml` on [FeedingType.BREAST]. */
fun sumSupplementMlInSlots(feedingSlots: Iterable<FeedingSlot>): Int =
    feedingSlots.sumOf { it.effectiveSupplementMl }

/**
 * Daily care record aggregating feeding slots, diaper counts, optional actual weight, and optional actual height.
 *
 * [hasBreastMilk], [supplementMl], and [supplementPerFeedingMl] are always derived from
 * [feedingSlots] so daily totals and status indicators stay consistent with individual entries.
 */
data class DayRecord(
    val date: LocalDate,
    val urineCount: Int = 0,
    val stoolCount: Int = 0,
    val weightGrams: Float? = null,
    val isActualWeightMeasurement: Boolean = false,
    val feedingSlots: List<FeedingSlot> = emptyList(),
    val heightMm: Int? = null,
    val isActualHeightMeasurement: Boolean = false,
) {
    val hasBreastMilk: Boolean
        get() = hasBreastMilkInSlots(feedingSlots)

    val supplementMl: Int
        get() = sumSupplementMlInSlots(feedingSlots)

    val feedingCount: Int
        get() = feedingSlots.size

    val feedingBreakdown: FeedingBreakdown
        get() = FeedingBreakdown.fromSlots(feedingSlots)

    val mixedFeedingCount: Int
        get() = feedingBreakdown.mixed

    val supplementPerFeedingMl: Float?
        get() = computeSupplementPerFeedingMl(supplementMl, feedingSlots.size)

    val hasAnyLoggedData: Boolean
        get() = feedingSlots.isNotEmpty() ||
            hasBreastMilk ||
            supplementMl > 0 ||
            urineCount > 0 ||
            stoolCount > 0 ||
            (isActualWeightMeasurement && weightGrams != null) ||
            (isActualHeightMeasurement && heightMm != null)

    val actualWeightDisplay: WeightDisplay?
        get() = weightGrams?.takeIf { isActualWeightMeasurement }?.let { grams ->
            WeightDisplay(
                grams = grams,
                isActual = true,
                measuredOnDate = date,
            )
        }

    val actualHeightDisplay: HeightDisplay?
        get() = heightMm?.takeIf { isActualHeightMeasurement }?.let { mm ->
            HeightDisplay(
                heightMm = mm,
                isActual = true,
                measuredOnDate = date,
            )
        }
}

/**
 * Computes average supplement intake per feeding in milliliters, or `null` when either
 * [feedingCount] or [totalSupplementMl] is non-positive.
 */
fun computeSupplementPerFeedingMl(totalSupplementMl: Int, feedingCount: Int): Float? {
    if (feedingCount <= 0 || totalSupplementMl <= 0) return null
    val ratio = totalSupplementMl.toFloat() / feedingCount.toFloat()
    return ratio.takeIf { it.isFinite() && it > 0f }
}

/**
 * Returns `true` when at least one feeding slot in [feedingSlots] includes breast milk
 * ([FeedingType.BREAST] or [FeedingType.MIXED]).
 */
fun hasBreastMilkInSlots(feedingSlots: Iterable<FeedingSlot>): Boolean =
    feedingSlots.any { it.feedingType == FeedingType.BREAST || it.feedingType == FeedingType.MIXED }

/** Counts feeding slots with [FeedingType.MIXED] (single source of truth across calendar & summaries). */
fun countMixedFeedingsInSlots(feedingSlots: Iterable<FeedingSlot>): Int =
    FeedingBreakdown.fromSlots(feedingSlots).mixed

/** Chronological feeding note prepared for summary sharing. */
data class SummaryNoteEntry(
    val date: LocalDate,
    val timeMinutesOfDay: Int,
    val note: String,
    val orderIndex: Int = 0,
)

/** Extracts non-blank notes from [slots], sorted chronologically by date, time, order, and ID. */
fun collectSummaryNotesFromSlots(slots: Iterable<FeedingSlot>): List<SummaryNoteEntry> =
    slots
        .asSequence()
        .sortedWith(
            compareBy<FeedingSlot>(
                { it.dayDate },
                { it.timeMinutesOfDay.coerceIn(0, 1439) },
                { it.orderIndex },
                { it.id },
            ),
        )
        .mapNotNull { slot ->
            val trimmed = slot.note.trim()
            if (trimmed.isEmpty()) {
                null
            } else {
                SummaryNoteEntry(
                    date = slot.dayDate,
                    timeMinutesOfDay = slot.timeMinutesOfDay.coerceIn(0, 1439),
                    note = trimmed,
                    orderIndex = slot.orderIndex,
                )
            }
        }
        .toList()

/** Extracts and chronologically sorts all non-blank feeding notes across [records]. */
fun collectSummaryNotesFromRecords(records: Iterable<DayRecord>): List<SummaryNoteEntry> =
    collectSummaryNotesFromSlots(
        records.flatMap { record ->
            record.feedingSlots.map { slot ->
                if (slot.dayDate == record.date) slot else slot.copy(dayDate = record.date)
            }
        },
    )

/** Weight value paired with whether it is an actual measurement or carried forward. */
data class WeightDisplay(
    val grams: Float,
    val isActual: Boolean,
    val measuredOnDate: LocalDate,
)

/** Height (length) value in canonical millimeters paired with whether it is an actual measurement or carried forward. */
data class HeightDisplay(
    val heightMm: Int,
    val isActual: Boolean,
    val measuredOnDate: LocalDate,
) {
    val heightCm: Float
        get() = heightMm / 10f
}

/** Computed height change relative to the previous actual measurement and/or birth height. */
data class HeightDeltaSummary(
    val currentHeightMm: Int,
    val currentDate: LocalDate,
    val previousActualHeightMm: Int? = null,
    val previousActualDate: LocalDate? = null,
    val deltaFromPreviousMm: Int? = null,
    val birthHeightMm: Int? = null,
    val birthDate: LocalDate? = null,
    val deltaFromBirthMm: Int? = null,
) {
    val isPreviousSameAsBirth: Boolean
        get() = previousActualDate != null && birthDate != null && previousActualDate == birthDate

    val hasAnyDelta: Boolean
        get() = deltaFromPreviousMm != null || deltaFromBirthMm != null

    val primaryDeltaMm: Int
        get() = deltaFromPreviousMm ?: deltaFromBirthMm ?: 0
}

/** Computed weight change relative to the previous actual measurement and/or birth weight. */
data class WeightDeltaSummary(
    val currentWeightGrams: Float,
    val currentDate: LocalDate,
    val previousActualWeightGrams: Float? = null,
    val previousActualDate: LocalDate? = null,
    val deltaFromPreviousGrams: Int? = null,
    val birthWeightGrams: Float? = null,
    val birthDate: LocalDate? = null,
    val deltaFromBirthGrams: Int? = null,
) {
    val isPreviousSameAsBirth: Boolean
        get() = previousActualDate != null && birthDate != null && previousActualDate == birthDate

    val hasAnyDelta: Boolean
        get() = deltaFromPreviousGrams != null || deltaFromBirthGrams != null

    val primaryDeltaGrams: Int
        get() = deltaFromPreviousGrams ?: deltaFromBirthGrams ?: 0
}

data class ResolvedDaySummary(
    val date: LocalDate,
    val feedingCount: Int,
    val mixedFeedingCount: Int = 0,
    val feedingBreakdown: FeedingBreakdown = FeedingBreakdown(mixed = mixedFeedingCount),
    val hasBreastMilk: Boolean,
    val supplementMl: Int,
    val urineCount: Int,
    val stoolCount: Int,
    val weightDisplay: WeightDisplay?,
    val hasAnyLoggedData: Boolean,
    val heightDisplay: HeightDisplay? = null,
) {
    val supplementPerFeedingMl: Float?
        get() = computeSupplementPerFeedingMl(supplementMl, feedingCount)
}

enum class TimeSeriesMetric {
    FEEDINGS,
    WEIGHT,
    HEIGHT,
    SUPPLEMENT_ML,
    SUPPLEMENT_PER_FEEDING,
    STOOL_COUNT,
    URINE_COUNT,
}

enum class TimeSeriesRange(val daysCount: Int?) {
    DAYS_7(7),
    DAYS_14(14),
    DAYS_30(30),
    SELECTED_MONTH(null),
}

data class TimeSeriesPoint(
    val date: LocalDate,
    val value: Float?,
    val isCarriedForward: Boolean = false,
    val sourceDate: LocalDate? = null,
    val hasRecord: Boolean = false,
)

/** Aggregated metrics and notes across an arbitrary set of user-selected calendar dates. */
data class SelectedDatesSummary(
    val selectedDates: List<LocalDate>,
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
    val ageRangeLabel: String? = null,
    val latestHeight: HeightDisplay? = null,
    val latestHeightDelta: HeightDeltaSummary? = null,
) {
    val selectedDaysCount: Int
        get() = selectedDates.size

    val supplementPerFeedingMl: Float?
        get() = computeSupplementPerFeedingMl(totalSupplementMl, totalFeedings)
}
