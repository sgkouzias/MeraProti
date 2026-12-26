package com.dayone.app.domain.usecase

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.HeightDeltaSummary
import com.dayone.app.domain.model.HeightDisplay

/**
 * Computes before/after height differences exclusively from actual height measurements
 * (`isActualHeightMeasurement == true`) using canonical integer millimeters (`heightMm`).
 */
class ComputeHeightDeltaUseCase {

    fun computeForActualDay(
        record: DayRecord?,
        priorActualHeight: HeightDisplay?,
        birthActualHeight: HeightDisplay?,
    ): HeightDeltaSummary? {
        val currentMm = record?.heightMm
        if (record == null || !record.isActualHeightMeasurement || currentMm == null) {
            return null
        }

        val validPrior = priorActualHeight?.takeIf {
            it.isActual && it.measuredOnDate.isBefore(record.date)
        }
        val validBirth = birthActualHeight?.takeIf {
            it.isActual && it.measuredOnDate.isBefore(record.date)
        }

        val deltaFromPrevious = validPrior?.let { currentMm - it.heightMm }
        val deltaFromBirth = validBirth?.let { currentMm - it.heightMm }

        if (deltaFromPrevious == null && deltaFromBirth == null) {
            return null
        }

        return HeightDeltaSummary(
            currentHeightMm = currentMm,
            currentDate = record.date,
            previousActualHeightMm = validPrior?.heightMm,
            previousActualDate = validPrior?.measuredOnDate,
            deltaFromPreviousMm = deltaFromPrevious,
            birthHeightMm = validBirth?.heightMm,
            birthDate = validBirth?.measuredOnDate,
            deltaFromBirthMm = deltaFromBirth,
        )
    }

    fun computeForLatestActualInPeriod(
        records: List<DayRecord>,
        priorActualBeforePeriod: HeightDisplay?,
        birthActualHeight: HeightDisplay?,
    ): HeightDeltaSummary? {
        val actuals = records
            .filter { it.actualHeightDisplay != null }
            .sortedBy { it.date }

        if (actuals.isEmpty()) return null

        val latest = actuals.last()
        val previousActual = actuals
            .dropLast(1)
            .lastOrNull()
            ?.actualHeightDisplay
            ?: priorActualBeforePeriod

        return computeForActualDay(
            record = latest,
            priorActualHeight = previousActual,
            birthActualHeight = birthActualHeight,
        )
    }
}
