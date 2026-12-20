package com.dayone.app.domain.validation

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot

enum class ValidationError {
    NEGATIVE_URINE_COUNT,
    URINE_COUNT_TOO_HIGH,
    NEGATIVE_STOOL_COUNT,
    STOOL_COUNT_TOO_HIGH,
    INVALID_WEIGHT_GRAMS,
    NEGATIVE_SLOT_AMOUNT_ML,
    SLOT_AMOUNT_ML_TOO_HIGH,
    DAILY_SUPPLEMENT_ML_TOO_HIGH,
    INVALID_TIME_MINUTES,
    SLOT_NOTE_TOO_LONG,
    TOO_MANY_SLOTS_PER_DAY,
    BABY_NAME_TOO_LONG,
    INVALID_BABY_NAME,
}

sealed interface ValidationResult {
    data object Valid : ValidationResult
    data class Invalid(val reason: ValidationError) : ValidationResult
}

/**
 * Validates user-entered baby profile names, feeding slots, and daily care records before persistence.
 */
class DayOneValidator {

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

    /** Validates time-of-day bounds (`0..1439`), supplement amount (`0..500 ml`), and note length (`<= 500` chars) on [slot]. */
    fun validateSlotFields(slot: FeedingSlot): ValidationResult {
        if (slot.timeMinutesOfDay !in MIN_TIME_MINUTES..MAX_TIME_MINUTES) {
            return ValidationResult.Invalid(ValidationError.INVALID_TIME_MINUTES)
        }
        val amount = slot.amountMl
        if (amount != null) {
            if (amount < MIN_SLOT_AMOUNT_ML) {
                return ValidationResult.Invalid(ValidationError.NEGATIVE_SLOT_AMOUNT_ML)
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

    /** Validates diaper counts, optional weight (`250..25000 g`), slot count (`<= 48`), slots, and daily supplement total on [record]. */
    fun validateDayRecord(record: DayRecord): ValidationResult {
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
        if (record.feedingSlots.size > MAX_SLOTS_PER_DAY) {
            return ValidationResult.Invalid(ValidationError.TOO_MANY_SLOTS_PER_DAY)
        }
        for (slot in record.feedingSlots) {
            val slotValidation = validateSlotFields(slot)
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
    }
}
