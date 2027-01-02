package com.dayone.app.domain.validation

import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.allowsSupplementMl
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

enum class ValidationError {
    NEGATIVE_URINE_COUNT,
    URINE_COUNT_TOO_HIGH,
    NEGATIVE_STOOL_COUNT,
    STOOL_COUNT_TOO_HIGH,
    INVALID_WEIGHT_GRAMS,
    INVALID_HEIGHT_CM,
    HEIGHT_OUT_OF_RANGE,
    NEGATIVE_SLOT_AMOUNT_ML,
    BREAST_FEEDING_ML_NOT_ALLOWED,
    SLOT_AMOUNT_ML_TOO_HIGH,
    DAILY_SUPPLEMENT_ML_TOO_HIGH,
    INVALID_TIME_MINUTES,
    DUPLICATE_SLOT_TIME,
    SLOT_NOTE_TOO_LONG,
    TOO_MANY_SLOTS_PER_DAY,
    BABY_NAME_TOO_LONG,
    INVALID_BABY_NAME,
    BIRTH_DATE_REQUIRED,
    FUTURE_BIRTH_DATE_NOT_ALLOWED,
    FUTURE_DATE_NOT_ALLOWED,
    FUTURE_TIME_NOT_ALLOWED,
}

sealed interface ValidationResult {
    data object Valid : ValidationResult
    data class Invalid(val reason: ValidationError) : ValidationResult
}

/** Non-blocking warning raised when a valid height measurement differs drastically from the prior actual value. */
data class HeightJumpWarning(
    val previousHeightMm: Int,
    val previousDate: LocalDate,
    val newHeightMm: Int,
    val deltaMm: Int,
    val daysBetween: Long,
)

/**
 * Thrown by persistence layers when an active feeding slot already exists for [dayDate] at the
 * exact minute-of-day [timeMinutesOfDay] (`HH:mm`).
 */
class DuplicateFeedingSlotTimeException(
    val dayDate: LocalDate,
    val timeMinutesOfDay: Int,
) : IllegalArgumentException(
    "Duplicate feeding slot time on $dayDate at minute $timeMinutesOfDay",
)

/**
 * Validates user-entered baby profile names, birth dates, feeding slots, and daily care records
 * before persistence, including local `ZoneId` future-timestamp guards.
 */
class DayOneValidator(
    private val clock: Clock = Clock.systemDefaultZone(),
) {

    fun currentLocalDateTime(): LocalDateTime = LocalDateTime.now(clock)

    fun isFutureDate(date: LocalDate, nowDate: LocalDate = LocalDate.now(clock)): Boolean =
        date.isAfter(nowDate)

    fun isFutureTimestamp(
        dayDate: LocalDate,
        timeMinutesOfDay: Int,
        now: LocalDateTime = currentLocalDateTime(),
    ): Boolean {
        val today = now.toLocalDate()
        return when {
            dayDate.isAfter(today) -> true
            dayDate == today -> timeMinutesOfDay > toCanonicalMinuteOfDay(now.toLocalTime())
            else -> false
        }
    }

    /** Validates that birth date is present and not after today in the local `ZoneId`. */
    fun validateBirthDate(
        birthDate: LocalDate?,
        nowDate: LocalDate = LocalDate.now(clock),
    ): ValidationResult = when {
        birthDate == null -> ValidationResult.Invalid(ValidationError.BIRTH_DATE_REQUIRED)
        birthDate.isAfter(nowDate) -> ValidationResult.Invalid(ValidationError.FUTURE_BIRTH_DATE_NOT_ALLOWED)
        else -> ValidationResult.Valid
    }

    /** Validates baby name length (`<= 80` trimmed chars) and rejects ISO control characters. */
    fun validateBabyName(rawName: String): ValidationResult {
        if (rawName.any { it.isISOControl() }) {
            return ValidationResult.Invalid(ValidationError.INVALID_BABY_NAME)
        }
        if (rawName.trim().length > MAX_BABY_NAME_LENGTH) {
            return ValidationResult.Invalid(ValidationError.BABY_NAME_TOO_LONG)
        }
        return ValidationResult.Valid
    }

    /**
     * Validates time-of-day bounds (`0..1439`), non-future timestamp, the `breast`/`ml` disallow
     * rule (positive `ml` rejected for [com.dayone.app.domain.model.FeedingType.BREAST]; `0` is
     * accepted for legacy compatibility and sanitized to `null` before persistence), supplement
     * amount (`0..500 ml`), and note length (`<= 500` chars) on [slot].
     */
    fun validateSlotFields(
        slot: FeedingSlot,
        now: LocalDateTime = currentLocalDateTime(),
    ): ValidationResult {
        if (slot.timeMinutesOfDay !in MIN_TIME_MINUTES..MAX_TIME_MINUTES) {
            return ValidationResult.Invalid(ValidationError.INVALID_TIME_MINUTES)
        }
        val today = now.toLocalDate()
        if (slot.dayDate.isAfter(today)) {
            return ValidationResult.Invalid(ValidationError.FUTURE_DATE_NOT_ALLOWED)
        }
        if (slot.dayDate == today && slot.timeMinutesOfDay > toCanonicalMinuteOfDay(now.toLocalTime())) {
            return ValidationResult.Invalid(ValidationError.FUTURE_TIME_NOT_ALLOWED)
        }
        val amount = slot.amountMl
        if (amount != null) {
            if (amount < MIN_SLOT_AMOUNT_ML) {
                return ValidationResult.Invalid(ValidationError.NEGATIVE_SLOT_AMOUNT_ML)
            }
            if (!slot.feedingType.allowsSupplementMl && amount > 0) {
                return ValidationResult.Invalid(ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED)
            }
            if (amount > MAX_SLOT_AMOUNT_ML) {
                return ValidationResult.Invalid(ValidationError.SLOT_AMOUNT_ML_TOO_HIGH)
            }
        }
        if (slot.note.trim().length > MAX_SLOT_NOTE_LENGTH) {
            return ValidationResult.Invalid(ValidationError.SLOT_NOTE_TOO_LONG)
        }
        return ValidationResult.Valid
    }

    /**
     * Checks that no other active feeding slot in [existingSlots] occupies the same calendar day
     * and exact minute (`HH:mm`) as [slot].
     *
     * During edits, [excludingSlotId] defaults to `slot.id` (when `> 0L`) so updating type, `ml`,
     * or notes without changing the timestamp is allowed. Soft-deleted tombstones are expected to
     * be filtered out by the caller before passing [existingSlots].
     */
    fun validateNoDuplicateSlotTime(
        slot: FeedingSlot,
        existingSlots: Iterable<FeedingSlot>,
        excludingSlotId: Long? = slot.id.takeIf { it > 0L },
    ): ValidationResult = if (
        hasDuplicateSlotTime(
            candidateDayDate = slot.dayDate,
            candidateTimeMinutes = slot.timeMinutesOfDay,
            existingSlots = existingSlots,
            excludingSlotId = excludingSlotId,
        )
    ) {
        ValidationResult.Invalid(ValidationError.DUPLICATE_SLOT_TIME)
    } else {
        ValidationResult.Valid
    }

    /** Validates the total daily supplement amount (`0..2000 ml`). */
    fun validateDailySupplementTotal(totalMl: Int): ValidationResult {
        if (totalMl < MIN_SLOT_AMOUNT_ML) {
            return ValidationResult.Invalid(ValidationError.NEGATIVE_SLOT_AMOUNT_ML)
        }
        if (totalMl > MAX_DAILY_SUPPLEMENT_ML) {
            return ValidationResult.Invalid(ValidationError.DAILY_SUPPLEMENT_ML_TOO_HIGH)
        }
        return ValidationResult.Valid
    }

    /** Validates optional height in canonical millimeters (`300..1500 mm`, i.e. `30..150 cm`). */
    fun validateHeightMm(heightMm: Int?): ValidationResult {
        if (heightMm == null) return ValidationResult.Valid
        if (heightMm <= 0) return ValidationResult.Invalid(ValidationError.INVALID_HEIGHT_CM)
        if (heightMm !in MIN_HEIGHT_MM..MAX_HEIGHT_MM) {
            return ValidationResult.Invalid(ValidationError.HEIGHT_OUT_OF_RANGE)
        }
        return ValidationResult.Valid
    }

    /** Validates optional height in centimeters (`30..150 cm`), rejecting NaN/infinite/non-positive values. */
    fun validateHeightCm(heightCm: Float?): ValidationResult {
        if (heightCm == null) return ValidationResult.Valid
        if (!heightCm.isFinite() || heightCm <= 0f) {
            return ValidationResult.Invalid(ValidationError.INVALID_HEIGHT_CM)
        }
        val mm = runCatching { HeightFormatter.cmToMm(heightCm) }
            .getOrElse { return ValidationResult.Invalid(ValidationError.HEIGHT_OUT_OF_RANGE) }
        return validateHeightMm(mm)
    }

    /**
     * Detects extreme (non-blocking) height jumps compared to [previousActualHeight]:
     * - decrease of `>= 2 cm`
     * - increase of `>= 8 cm` within `<= 30` days
     * - single increase of `>= 15 cm` regardless of interval
     */
    fun detectHeightJumpWarning(
        newHeightMm: Int,
        newDate: LocalDate,
        previousActualHeight: HeightDisplay?,
    ): HeightJumpWarning? {
        val prior = previousActualHeight?.takeIf {
            it.isActual && it.measuredOnDate.isBefore(newDate)
        } ?: return null

        val deltaMm = newHeightMm - prior.heightMm
        val daysBetween = ChronoUnit.DAYS.between(prior.measuredOnDate, newDate)
        val isExtremeDecrease = deltaMm <= -HEIGHT_JUMP_WARNING_DECREASE_MM
        val isSharpShortTermIncrease =
            daysBetween <= HEIGHT_JUMP_SHORT_INTERVAL_DAYS &&
                deltaMm >= HEIGHT_JUMP_SHORT_INTERVAL_INCREASE_MM
        val isExtremeIncrease = deltaMm >= HEIGHT_JUMP_WARNING_INCREASE_MM

        return if (isExtremeDecrease || isSharpShortTermIncrease || isExtremeIncrease) {
            HeightJumpWarning(
                previousHeightMm = prior.heightMm,
                previousDate = prior.measuredOnDate,
                newHeightMm = newHeightMm,
                deltaMm = deltaMm,
                daysBetween = daysBetween,
            )
        } else {
            null
        }
    }

    /** Validates non-future date, diaper counts, optional weight (`250..25000 g`), optional height (`30..150 cm`), slot count (`<= 48`), slots, and daily supplement total on [record]. */
    fun validateDayRecord(
        record: DayRecord,
        now: LocalDateTime = currentLocalDateTime(),
    ): ValidationResult {
        if (record.date.isAfter(now.toLocalDate())) {
            return ValidationResult.Invalid(ValidationError.FUTURE_DATE_NOT_ALLOWED)
        }
        if (record.urineCount < MIN_DIAPER_COUNT) {
            return ValidationResult.Invalid(ValidationError.NEGATIVE_URINE_COUNT)
        }
        if (record.urineCount > MAX_DIAPER_COUNT) {
            return ValidationResult.Invalid(ValidationError.URINE_COUNT_TOO_HIGH)
        }
        if (record.stoolCount < MIN_DIAPER_COUNT) {
            return ValidationResult.Invalid(ValidationError.NEGATIVE_STOOL_COUNT)
        }
        if (record.stoolCount > MAX_DIAPER_COUNT) {
            return ValidationResult.Invalid(ValidationError.STOOL_COUNT_TOO_HIGH)
        }
        if (record.weightGrams != null &&
            (!record.weightGrams.isFinite() ||
                record.weightGrams < MIN_WEIGHT_GRAMS ||
                record.weightGrams > MAX_WEIGHT_GRAMS)
        ) {
            return ValidationResult.Invalid(ValidationError.INVALID_WEIGHT_GRAMS)
        }
        val heightValidation = validateHeightMm(record.heightMm)
        if (heightValidation is ValidationResult.Invalid) {
            return heightValidation
        }
        if (record.feedingSlots.size > MAX_SLOTS_PER_DAY) {
            return ValidationResult.Invalid(ValidationError.TOO_MANY_SLOTS_PER_DAY)
        }
        for (slot in record.feedingSlots) {
            val slotValidation = validateSlotFields(slot, now)
            if (slotValidation is ValidationResult.Invalid) {
                return slotValidation
            }
        }
        val totalValidation = validateDailySupplementTotal(record.supplementMl)
        if (totalValidation is ValidationResult.Invalid) {
            return totalValidation
        }
        return ValidationResult.Valid
    }

    companion object {
        const val MIN_TIME_MINUTES = 0
        const val MAX_TIME_MINUTES = 1439
        const val MIN_SLOT_AMOUNT_ML = 0
        const val MAX_SLOT_AMOUNT_ML = 500
        const val MAX_DAILY_SUPPLEMENT_ML = 2000
        const val MAX_SLOTS_PER_DAY = 48
        const val MAX_SLOT_NOTE_LENGTH = 500
        const val MAX_BABY_NAME_LENGTH = 80
        const val MIN_DIAPER_COUNT = 0
        const val MAX_DIAPER_COUNT = 40
        const val MIN_WEIGHT_GRAMS = 250f
        const val MAX_WEIGHT_GRAMS = 25_000f
        const val MIN_HEIGHT_CM = 30
        const val MAX_HEIGHT_CM = 150
        const val MIN_HEIGHT_MM = MIN_HEIGHT_CM * 10
        const val MAX_HEIGHT_MM = MAX_HEIGHT_CM * 10
        const val HEIGHT_JUMP_WARNING_DECREASE_MM = 20
        const val HEIGHT_JUMP_WARNING_INCREASE_MM = 150
        const val HEIGHT_JUMP_SHORT_INTERVAL_DAYS = 30L
        const val HEIGHT_JUMP_SHORT_INTERVAL_INCREASE_MM = 80

        /**
         * Converts [time] to the canonical minute-of-day (`0..1439`) truncated strictly to
         * `HH:mm` granularity so seconds/nanoseconds never cause mismatches.
         */
        fun toCanonicalMinuteOfDay(time: LocalTime): Int {
            val truncated = time.truncatedTo(ChronoUnit.MINUTES)
            return truncated.hour * 60 + truncated.minute
        }

        /**
         * Normalizes [timeMinutesOfDay] to the valid `0..1439` range (`HH:mm`), or returns `null`
         * when out of bounds.
         */
        fun normalizeTimeMinutesOfDay(timeMinutesOfDay: Int): Int? =
            timeMinutesOfDay.takeIf { it in MIN_TIME_MINUTES..MAX_TIME_MINUTES }

        /**
         * Single shared duplicate-timestamp check used across UI, use cases, DAO transactions, and
         * repositories. Compares entries on the exact same [LocalDate] at `HH:mm` granularity.
         *
         * Invariant: when editing an existing slot (`id > 0L`), pass [excludingSlotId] so the slot
         * never conflicts with itself. Deleted slots (tombstones) must already be excluded from
         * [existingSlots] so soft-deleted or undone slots do not trigger false collisions.
         */
        fun hasDuplicateSlotTime(
            candidateDayDate: LocalDate,
            candidateTimeMinutes: Int,
            existingSlots: Iterable<FeedingSlot>,
            excludingSlotId: Long? = null,
        ): Boolean {
            val normalizedCandidate = normalizeTimeMinutesOfDay(candidateTimeMinutes) ?: return false
            val excludedId = excludingSlotId?.takeIf { it > 0L }
            return existingSlots.any { existing ->
                existing.dayDate == candidateDayDate &&
                    (excludedId == null || existing.id != excludedId) &&
                    normalizeTimeMinutesOfDay(existing.timeMinutesOfDay) == normalizedCandidate
            }
        }
    }
}
