package com.dayone.app.domain.usecase

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.sanitizeForPersistence
import com.dayone.app.domain.repository.DayOneRepository
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult

sealed interface SaveRecordResult {
    data object Success : SaveRecordResult
    data class Error(val error: ValidationError) : SaveRecordResult
}

/**
 * Validates and persists a [DayRecord], normalizing measurement actual flags and sanitizing
 * feeding slots (`breast`/`ml` cleared to `null` and notes trimmed).
 */
class SaveDayRecordUseCase(
    private val repository: DayOneRepository,
    private val validator: DayOneValidator = DayOneValidator(),
) {

    /** Validates [record] and writes it to [repository], returning a [SaveRecordResult]. */
    suspend operator fun invoke(record: DayRecord): SaveRecordResult {
        val validation = validator.validateDayRecord(record)
        if (validation is ValidationResult.Invalid) {
            return SaveRecordResult.Error(validation.reason)
        }

        val sanitized = record.copy(
            isActualWeightMeasurement = record.weightGrams != null,
            isActualHeightMeasurement = record.heightMm != null,
            feedingSlots = record.feedingSlots.map { it.sanitizeForPersistence() },
        )
        repository.saveDayRecord(sanitized)
        return SaveRecordResult.Success
    }
}
