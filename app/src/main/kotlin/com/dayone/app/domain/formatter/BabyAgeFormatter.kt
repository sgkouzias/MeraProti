package com.dayone.app.domain.formatter

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Exact age decomposition relative to a baby's date of birth in the local calendar (`ZoneId`).
 */
data class BabyAgeSnapshot(
    val birthDate: LocalDate,
    val targetDate: LocalDate,
    val elapsedDays: Int,
    val dayOfLife: Int,
    val completedWeeks: Int,
    val remainingWeekDays: Int,
    val completedCalendarMonths: Int,
    val remainingMonthDays: Int,
)

/**
 * Pure Kotlin calculator for baby age across calendar cells, daily/monthly/period summaries,
 * and share exports.
 *
 * Rules:
 * - Any date strictly before [birthDate] returns `null` (never negative numbers).
 * - Calendar cells display day-of-life (`ημ. 1` on DOB, `ημ. 2` on DOB+1, ...).
 * - Up to 12 weeks (84 elapsed days, 7-day steps from DOB) summaries report weeks (e.g. `6 εβδ.`).
 * - After 12 weeks through 1 year, summaries report calendar months anchored to DOB's day-of-month
 *   with safe end-of-month clamping via [LocalDate.plusMonths] (not 4-week months).
 */
object BabyAgeCalculator {

    const val WEEKS_REGIME_MAX_ELAPSED_DAYS = 84 // 12 weeks * 7 days

    /**
     * Decomposes elapsed age between [birthDate] and [targetDate] in local calendar units.
     *
     * Returns `null` when [targetDate] precedes [birthDate] so negative ages are never produced.
     * Calendar months are anchored via [LocalDate.plusMonths] for safe end-of-month clamping.
     */
    fun calculate(birthDate: LocalDate, targetDate: LocalDate): BabyAgeSnapshot? {
        if (targetDate.isBefore(birthDate)) return null

        val elapsedDays = ChronoUnit.DAYS.between(birthDate, targetDate).toInt()
        val dayOfLife = elapsedDays + 1
        val completedWeeks = elapsedDays / 7
        val remainingWeekDays = elapsedDays % 7

        var months = (targetDate.year - birthDate.year) * 12 +
            (targetDate.monthValue - birthDate.monthValue)
        while (months > 0 && birthDate.plusMonths(months.toLong()).isAfter(targetDate)) {
            months--
        }
        val monthAnchor = birthDate.plusMonths(months.toLong())
        val remainingMonthDays = ChronoUnit.DAYS.between(monthAnchor, targetDate).toInt()

        return BabyAgeSnapshot(
            birthDate = birthDate,
            targetDate = targetDate,
            elapsedDays = elapsedDays,
            dayOfLife = dayOfLife,
            completedWeeks = completedWeeks,
            remainingWeekDays = remainingWeekDays,
            completedCalendarMonths = months,
            remainingMonthDays = remainingMonthDays,
        )
    }
}

/**
 * Concise Greek formatters for baby age across calendar cells, cards, and shareable summaries.
 */
object BabyAgeFormatter {

    /**
     * Returns day-of-life label (`ημ. 1`, `ημ. 2`, ...) for [targetDate] >= [birthDate],
     * or `null` when [birthDate] is missing or [targetDate] < [birthDate].
     */
    fun formatCalendarCellDayAge(birthDate: LocalDate?, targetDate: LocalDate): String? {
        if (birthDate == null || targetDate.isBefore(birthDate)) return null
        val dayOfLife = ChronoUnit.DAYS.between(birthDate, targetDate) + 1L
        return "ημ. $dayOfLife"
    }

    /**
     * Formats baby age on [targetDate] according to developmental regimes:
     * - `0..6` elapsed days: `ημ. 1` .. `ημ. 7`
     * - `7..84` elapsed days (up to 12 weeks): `1 εβδ.`, `1 εβδ. 3 ημ.`, `6 εβδ.`, `12 εβδ.`
     * - `> 84` elapsed days and `< 12` calendar months: `2 μην. 24 ημ.`, `3 μην.`, `11 μην. 20 ημ.`
     * - `>= 12` calendar months: `1 έτος`, `1 έτος 3 μην.`, `2 έτη`
     */
    fun formatSummaryAge(birthDate: LocalDate?, targetDate: LocalDate): String? {
        val age = birthDate?.let { BabyAgeCalculator.calculate(it, targetDate) } ?: return null
        return formatSnapshot(age)
    }

    /**
     * Formats an age range across arbitrary selected [dates], safely filtering out dates `< DOB`.
     * Returns `null` when [birthDate] is missing or no selected date is on or after [birthDate].
     */
    fun formatPeriodAgeRange(birthDate: LocalDate?, dates: Collection<LocalDate>): String? {
        if (birthDate == null) return null
        val valid = dates.asSequence().filter { !it.isBefore(birthDate) }.sorted().toList()
        if (valid.isEmpty()) return null

        val first = valid.first()
        val last = valid.last()
        if (first == last) {
            return formatSummaryAge(birthDate, first)
        }

        val firstElapsed = ChronoUnit.DAYS.between(birthDate, first)
        val lastElapsed = ChronoUnit.DAYS.between(birthDate, last)
        if (firstElapsed < 7L && lastElapsed < 7L) {
            return "ημ. ${firstElapsed + 1L}–${lastElapsed + 1L}"
        }

        val startLabel = formatSummaryAge(birthDate, first) ?: return null
        val endLabel = formatSummaryAge(birthDate, last) ?: return startLabel
        return if (startLabel == endLabel) startLabel else "$startLabel – $endLabel"
    }

    /**
     * Formats an age range for the closed interval `[startDate, endDate]`, clamping the start
     * to [birthDate] when part of the interval precedes birth.
     */
    fun formatPeriodAgeRange(
        birthDate: LocalDate?,
        startDate: LocalDate,
        endDate: LocalDate,
    ): String? {
        if (birthDate == null || endDate.isBefore(birthDate) || endDate.isBefore(startDate)) {
            return null
        }
        val effectiveStart = if (startDate.isBefore(birthDate)) birthDate else startDate
        return formatPeriodAgeRange(birthDate, listOf(effectiveStart, endDate))
    }

    private fun formatSnapshot(age: BabyAgeSnapshot): String = when {
        age.elapsedDays < 7 -> "ημ. ${age.dayOfLife}"
        age.elapsedDays <= BabyAgeCalculator.WEEKS_REGIME_MAX_ELAPSED_DAYS -> {
            if (age.remainingWeekDays == 0) {
                "${age.completedWeeks} εβδ."
            } else {
                "${age.completedWeeks} εβδ. ${age.remainingWeekDays} ημ."
            }
        }
        age.completedCalendarMonths < 12 -> {
            val monthLabel = formatMonths(age.completedCalendarMonths)
            if (age.remainingMonthDays == 0) {
                monthLabel
            } else {
                "$monthLabel ${age.remainingMonthDays} ημ."
            }
        }
        else -> {
            val years = age.completedCalendarMonths / 12
            val remMonths = age.completedCalendarMonths % 12
            val yearLabel = if (years == 1) "1 έτος" else "$years έτη"
            when {
                remMonths > 0 -> "$yearLabel ${formatMonths(remMonths)}"
                age.remainingMonthDays > 0 -> "$yearLabel ${age.remainingMonthDays} ημ."
                else -> yearLabel
            }
        }
    }

    private fun formatMonths(count: Int): String =
        if (count == 1) "1 μήν." else "$count μην."
}
