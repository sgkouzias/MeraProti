package com.dayone.app.domain.usecase

import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.effectiveSupplementMl
import com.dayone.app.domain.model.sanitizeForPersistence
import com.dayone.app.domain.model.sumSupplementMlInSlots
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.DuplicateFeedingSlotTimeException
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SlotResult {
    data object Success : SlotResult
    data class Error(val error: ValidationError) : SlotResult
}

/**
 * Validates, sanitizes (`breast`/`ml` cleared to `null` and notes trimmed), enforces exact-minute
 * (`HH:mm`) uniqueness among active slots on the same day, and persists feeding-slot additions,
 * edits, deletions, and Undo restorations.
 *
 * Uses [slotMutationMutex] to serialize concurrent mutations (e.g. rapid double-taps) while the
 * underlying repository/DAO transaction enforces the same invariant atomically as a second guard.
 */
class ManageFeedingSlotUseCase(
    private val repository: DayOneRepository,
    private val validator: DayOneValidator = DayOneValidator(),
) {

    private val slotMutationMutex = Mutex()

    /**
     * Validates [slot] (including disallowing positive `ml` on exclusive breastfeeding and
     * duplicate exact `HH:mm` timestamps on the same day), checks the daily supplement cap,
     * sanitizes `amountMl`/`note`, appends it after existing slots for the day, and saves it.
     */
    suspend fun addSlot(slot: FeedingSlot): SlotResult {
        val fieldValidation = validator.validateSlotFields(slot)
        if (fieldValidation is ValidationResult.Invalid) {
            return SlotResult.Error(fieldValidation.reason)
        }

        val sanitized = slot.sanitizeForPersistence()
        return slotMutationMutex.withLock {
            val existingSlots = repository.observeDayRecord(sanitized.dayDate).first()?.feedingSlots.orEmpty()
            val duplicateValidation = validator.validateNoDuplicateSlotTime(
                slot = sanitized,
                existingSlots = existingSlots,
                excludingSlotId = null,
            )
            if (duplicateValidation is ValidationResult.Invalid) {
                return@withLock SlotResult.Error(duplicateValidation.reason)
            }

            val projectedTotal = sumSupplementMlInSlots(existingSlots) + sanitized.effectiveSupplementMl
            val totalValidation = validator.validateDailySupplementTotal(projectedTotal)
            if (totalValidation is ValidationResult.Invalid) {
                return@withLock SlotResult.Error(totalValidation.reason)
            }

            val currentCount = repository.getSlotCountForDay(sanitized.dayDate)
            if (currentCount >= DayOneValidator.MAX_SLOTS_PER_DAY) {
                return@withLock SlotResult.Error(ValidationError.TOO_MANY_SLOTS_PER_DAY)
            }

            try {
                repository.addFeedingSlot(
                    sanitized.copy(orderIndex = currentCount),
                )
                SlotResult.Success
            } catch (_: DuplicateFeedingSlotTimeException) {
                SlotResult.Error(ValidationError.DUPLICATE_SLOT_TIME)
            }
        }
    }

    /**
     * Validates [slot] (including disallowing positive `ml` on exclusive breastfeeding and
     * duplicate exact `HH:mm` timestamps while self-excluding `slot.id` so edits changing only
     * type, `ml`, or notes succeed), checks the daily supplement cap, sanitizes `amountMl`/`note`,
     * and updates its stored values while preserving its day and order.
     */
    suspend fun updateSlot(slot: FeedingSlot): SlotResult {
        val fieldValidation = validator.validateSlotFields(slot)
        if (fieldValidation is ValidationResult.Invalid) {
            return SlotResult.Error(fieldValidation.reason)
        }

        val sanitized = slot.sanitizeForPersistence()
        return slotMutationMutex.withLock {
            val existingSlots = repository.observeDayRecord(sanitized.dayDate).first()?.feedingSlots.orEmpty()
            // Self-exclude sanitized.id so saving without changing HH:mm succeeds.
            val duplicateValidation = validator.validateNoDuplicateSlotTime(
                slot = sanitized,
                existingSlots = existingSlots,
                excludingSlotId = sanitized.id,
            )
            if (duplicateValidation is ValidationResult.Invalid) {
                return@withLock SlotResult.Error(duplicateValidation.reason)
            }

            val otherTotal = sumSupplementMlInSlots(existingSlots.filter { it.id != sanitized.id })
            val projectedTotal = otherTotal + sanitized.effectiveSupplementMl
            val totalValidation = validator.validateDailySupplementTotal(projectedTotal)
            if (totalValidation is ValidationResult.Invalid) {
                return@withLock SlotResult.Error(totalValidation.reason)
            }

            try {
                repository.updateFeedingSlot(sanitized)
                SlotResult.Success
            } catch (_: DuplicateFeedingSlotTimeException) {
                SlotResult.Error(ValidationError.DUPLICATE_SLOT_TIME)
            }
        }
    }

    /** Deletes the feeding slot identified by [slotId] and resyncs the day's supplement total. */
    suspend fun deleteSlot(slotId: Long) {
        slotMutationMutex.withLock {
            repository.deleteFeedingSlot(slotId)
        }
    }

    /**
     * Re-inserts a previously deleted [slot] with its original day, time, type, `ml`, note, and
     * order index after validating fields, active-slot `HH:mm` uniqueness (the soft-deleted slot
     * is already absent from active reads, so normal Undo never self-conflicts while preventing
     * collisions if another feeding was added at the same minute), daily supplement cap, and max
     * slots per day.
     */
    suspend fun restoreSlot(slot: FeedingSlot): SlotResult {
        val fieldValidation = validator.validateSlotFields(slot)
        if (fieldValidation is ValidationResult.Invalid) {
            return SlotResult.Error(fieldValidation.reason)
        }

        val sanitized = slot.sanitizeForPersistence()
        return slotMutationMutex.withLock {
            val existingSlots = repository.observeDayRecord(sanitized.dayDate).first()?.feedingSlots.orEmpty()
            val duplicateValidation = validator.validateNoDuplicateSlotTime(
                slot = sanitized,
                existingSlots = existingSlots,
                excludingSlotId = null,
            )
            if (duplicateValidation is ValidationResult.Invalid) {
                return@withLock SlotResult.Error(duplicateValidation.reason)
            }

            val projectedTotal = sumSupplementMlInSlots(existingSlots) + sanitized.effectiveSupplementMl
            val totalValidation = validator.validateDailySupplementTotal(projectedTotal)
            if (totalValidation is ValidationResult.Invalid) {
                return@withLock SlotResult.Error(totalValidation.reason)
            }

            val currentCount = repository.getSlotCountForDay(sanitized.dayDate)
            if (currentCount >= DayOneValidator.MAX_SLOTS_PER_DAY) {
                return@withLock SlotResult.Error(ValidationError.TOO_MANY_SLOTS_PER_DAY)
            }

            try {
                repository.addFeedingSlot(
                    sanitized.copy(id = 0L),
                )
                SlotResult.Success
            } catch (_: DuplicateFeedingSlotTimeException) {
                SlotResult.Error(ValidationError.DUPLICATE_SLOT_TIME)
            }
        }
    }
}
