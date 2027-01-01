package com.dayone.app.domain.usecase

import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.effectiveSupplementMl
import com.dayone.app.domain.model.sanitizeForPersistence
import com.dayone.app.domain.model.sumSupplementMlInSlots
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import kotlinx.coroutines.flow.first

sealed interface SlotResult {
    data object Success : SlotResult
    data class Error(val error: ValidationError) : SlotResult
}

/**
 * Validates, sanitizes (`breast`/`ml` cleared to `null` and notes trimmed), and persists
 * feeding-slot additions, edits, and deletions.
 */
class ManageFeedingSlotUseCase(
    private val repository: DayOneRepository,
    private val validator: DayOneValidator = DayOneValidator(),
) {

    /**
     * Validates [slot] (including disallowing positive `ml` on exclusive breastfeeding), checks
     * the daily supplement cap, sanitizes `amountMl`/`note`, appends it after existing slots for
     * the day, and saves it.
     */
    suspend fun addSlot(slot: FeedingSlot): SlotResult {
        val fieldValidation = validator.validateSlotFields(slot)
        if (fieldValidation is ValidationResult.Invalid) {
            return SlotResult.Error(fieldValidation.reason)
        }

        val sanitized = slot.sanitizeForPersistence()
        val existingSlots = repository.observeDayRecord(sanitized.dayDate).first()?.feedingSlots.orEmpty()
        val projectedTotal = sumSupplementMlInSlots(existingSlots) + sanitized.effectiveSupplementMl
        val totalValidation = validator.validateDailySupplementTotal(projectedTotal)
        if (totalValidation is ValidationResult.Invalid) {
            return SlotResult.Error(totalValidation.reason)
        }

        val currentCount = repository.getSlotCountForDay(sanitized.dayDate)
        if (currentCount >= DayOneValidator.MAX_SLOTS_PER_DAY) {
            return SlotResult.Error(ValidationError.TOO_MANY_SLOTS_PER_DAY)
        }

        repository.addFeedingSlot(
            sanitized.copy(orderIndex = currentCount),
        )
        return SlotResult.Success
    }

    /**
     * Validates [slot] (including disallowing positive `ml` on exclusive breastfeeding), checks
     * the daily supplement cap, sanitizes `amountMl`/`note`, and updates its stored values while
     * preserving its day and order.
     */
    suspend fun updateSlot(slot: FeedingSlot): SlotResult {
        val fieldValidation = validator.validateSlotFields(slot)
        if (fieldValidation is ValidationResult.Invalid) {
            return SlotResult.Error(fieldValidation.reason)
        }

        val sanitized = slot.sanitizeForPersistence()
        val existingSlots = repository.observeDayRecord(sanitized.dayDate).first()?.feedingSlots.orEmpty()
        val otherTotal = sumSupplementMlInSlots(existingSlots.filter { it.id != sanitized.id })
        val projectedTotal = otherTotal + sanitized.effectiveSupplementMl
        val totalValidation = validator.validateDailySupplementTotal(projectedTotal)
        if (totalValidation is ValidationResult.Invalid) {
            return SlotResult.Error(totalValidation.reason)
        }

        repository.updateFeedingSlot(sanitized)
        return SlotResult.Success
    }

    /** Deletes the feeding slot identified by [slotId] and resyncs the day's supplement total. */
    suspend fun deleteSlot(slotId: Long) {
        repository.deleteFeedingSlot(slotId)
    }

    /**
     * Re-inserts a previously deleted [slot] with its original day, time, type, `ml`, note, and
     * order index after validating fields, daily supplement cap, and max slots per day.
     */
    suspend fun restoreSlot(slot: FeedingSlot): SlotResult {
        val fieldValidation = validator.validateSlotFields(slot)
        if (fieldValidation is ValidationResult.Invalid) {
            return SlotResult.Error(fieldValidation.reason)
        }

        val sanitized = slot.sanitizeForPersistence()
        val existingSlots = repository.observeDayRecord(sanitized.dayDate).first()?.feedingSlots.orEmpty()
        val projectedTotal = sumSupplementMlInSlots(existingSlots) + sanitized.effectiveSupplementMl
        val totalValidation = validator.validateDailySupplementTotal(projectedTotal)
        if (totalValidation is ValidationResult.Invalid) {
            return SlotResult.Error(totalValidation.reason)
        }

        val currentCount = repository.getSlotCountForDay(sanitized.dayDate)
        if (currentCount >= DayOneValidator.MAX_SLOTS_PER_DAY) {
            return SlotResult.Error(ValidationError.TOO_MANY_SLOTS_PER_DAY)
        }

        repository.addFeedingSlot(
            sanitized.copy(id = 0L),
        )
        return SlotResult.Success
    }
}
