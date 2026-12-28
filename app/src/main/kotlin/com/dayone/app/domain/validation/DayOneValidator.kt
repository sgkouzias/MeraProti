package com.dayone.app.domain.validation

import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.allowsSupplementMl
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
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
            dayDate == today -> timeMinutesOfDay > now.hour * 60 + now.minute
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
        if (slot.dayDate == today && slot.timeMinutesOfDay > now.hour * 60 + now.minute) {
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
    }
}
