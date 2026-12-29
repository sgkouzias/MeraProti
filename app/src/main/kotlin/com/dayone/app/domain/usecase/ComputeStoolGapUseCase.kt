package com.dayone.app.domain.usecase

import com.dayone.app.domain.model.DayRecord
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Result of evaluating calendar-day stool frequency strictly using [LocalDate].
 *
 * No hourly or timestamp math is used because stool counts are stored solely as daily totals.
 */
data class StoolGapStatus(
    val targetDate: LocalDate,
    val referenceDate: LocalDate,
    val daysSince: Int,
    val isUsingBirthDateFallback: Boolean,
) {
    /** True when at least [WARNING_THRESHOLD_DAYS] calendar days have elapsed without a stool. */
    val shouldShowWarning: Boolean
        get() = daysSince >= WARNING_THRESHOLD_DAYS

    companion object {
        const val WARNING_THRESHOLD_DAYS: Int = 2
    }
}

/**
 * Computes the calendar-day gap since the most recent recorded stool (`stoolCount > 0`) on or
 * before `targetDate`, strictly via [LocalDate] and [ChronoUnit.DAYS.between].
 *
 * - **Backdated safety:** only dates `<= targetDate` are considered so later entries never suppress
 *   or distort warnings when inspecting historical days.
 * - **Birth-date fallback:** if no stool is recorded on or before `targetDate`, `birthDate` (DOB)
 *   is used as the reference date. Dates strictly before `birthDate` return `null`.
 * - **Non-blocking:** this status is purely informational and must never block saving any record.
 */
class ComputeStoolGapUseCase {

    fun compute(
        targetDate: LocalDate,
        currentDayStoolCount: Int,
        latestPriorStoolDate: LocalDate?,
        birthDate: LocalDate?,
    ): StoolGapStatus? {
        if (birthDate != null && targetDate.isBefore(birthDate)) {
            return null
        }

        if (currentDayStoolCount > 0) {
            return StoolGapStatus(
                targetDate = targetDate,
                referenceDate = targetDate,
                daysSince = 0,
                isUsingBirthDateFallback = false,
            )
        }

        val validPriorStoolDate = latestPriorStoolDate?.takeIf {
            it.isBefore(targetDate) && (birthDate == null || !it.isBefore(birthDate))
        }

        val (referenceDate, usingDobFallback) = when {
            validPriorStoolDate != null -> validPriorStoolDate to false
            birthDate != null -> birthDate to true
            else -> return null
        }

        val days = ChronoUnit.DAYS.between(referenceDate, targetDate)
        if (days < 0L) {
            return null
        }

        return StoolGapStatus(
            targetDate = targetDate,
            referenceDate = referenceDate,
            daysSince = days.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            isUsingBirthDateFallback = usingDobFallback,
        )
    }

    fun computeFromRecords(
        targetDate: LocalDate,
        records: Iterable<DayRecord>,
        birthDate: LocalDate?,
    ): StoolGapStatus? {
        val currentDayStoolCount = records.firstOrNull { it.date == targetDate }?.stoolCount ?: 0
        val latestPriorStoolDate = records.asSequence()
            .filter { it.date.isBefore(targetDate) && it.stoolCount > 0 }
            .map { it.date }
            .maxOrNull()
        return compute(
            targetDate = targetDate,
            currentDayStoolCount = currentDayStoolCount,
            latestPriorStoolDate = latestPriorStoolDate,
            birthDate = birthDate,
        )
    }
}
