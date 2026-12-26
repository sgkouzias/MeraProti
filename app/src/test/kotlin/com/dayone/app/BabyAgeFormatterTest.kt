package com.dayone.app

import com.dayone.app.domain.formatter.BabyAgeCalculator
import com.dayone.app.domain.formatter.BabyAgeFormatter
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SelectedDatesShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.BuildSelectedDatesSummaryUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.share.ChartShareCardRenderer
import com.dayone.app.ui.share.ChartShareInput
import com.dayone.app.ui.share.DaySummaryCardRenderer
import com.dayone.app.ui.timeseries.MetricSummaryStats
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BabyAgeFormatterTest {

    @Test
    fun `pre-birth dates return null and never negative numbers`() {
        val dob = LocalDate.of(2026, 3, 10)
        assertNull(BabyAgeCalculator.calculate(dob, dob.minusDays(1)))
        assertNull(BabyAgeFormatter.formatCalendarCellDayAge(dob, dob.minusDays(1)))
        assertNull(BabyAgeFormatter.formatCalendarCellDayAge(dob, dob.minusDays(30)))
        assertNull(BabyAgeFormatter.formatSummaryAge(dob, dob.minusDays(1)))
        assertNull(BabyAgeFormatter.formatPeriodAgeRange(dob, listOf(dob.minusDays(5), dob.minusDays(1))))
        assertNull(BabyAgeFormatter.formatPeriodAgeRange(dob, dob.minusDays(10), dob.minusDays(1)))
        assertNull(BabyAgeFormatter.formatCalendarCellDayAge(null, dob))
        assertNull(BabyAgeFormatter.formatSummaryAge(null, dob))
    }

    @Test
    fun `calendar cell day-of-life counts from day 1 on DOB`() {
        val dob = LocalDate.of(2026, 12, 10)
        assertEquals("ημ. 1", BabyAgeFormatter.formatCalendarCellDayAge(dob, dob))
        assertEquals("ημ. 2", BabyAgeFormatter.formatCalendarCellDayAge(dob, dob.plusDays(1)))
        assertEquals("ημ. 10", BabyAgeFormatter.formatCalendarCellDayAge(dob, dob.plusDays(9)))
        assertEquals("ημ. 366", BabyAgeFormatter.formatCalendarCellDayAge(dob, dob.plusDays(365)))
    }

    @Test
    fun `weeks regime uses exact 7-day steps from DOB up to 12 weeks`() {
        val dob = LocalDate.of(2026, 3, 10)
        assertEquals("ημ. 1", BabyAgeFormatter.formatSummaryAge(dob, dob))
        assertEquals("ημ. 7", BabyAgeFormatter.formatSummaryAge(dob, dob.plusDays(6)))
        assertEquals("1 εβδ.", BabyAgeFormatter.formatSummaryAge(dob, dob.plusDays(7)))
        assertEquals("1 εβδ. 3 ημ.", BabyAgeFormatter.formatSummaryAge(dob, dob.plusDays(10)))
        assertEquals("6 εβδ.", BabyAgeFormatter.formatSummaryAge(dob, dob.plusDays(42)))
        assertEquals("8 εβδ.", BabyAgeFormatter.formatSummaryAge(dob, dob.plusDays(56)))
        assertEquals("12 εβδ.", BabyAgeFormatter.formatSummaryAge(dob, dob.plusDays(84)))
    }

    @Test
    fun `calendar months regime anchors to DOB day-of-month with safe clamping`() {
        val march10 = LocalDate.of(2026, 3, 10)
        assertEquals(1, BabyAgeCalculator.calculate(march10, LocalDate.of(2026, 4, 10))!!.completedCalendarMonths)
        assertEquals(0, BabyAgeCalculator.calculate(march10, LocalDate.of(2026, 4, 9))!!.completedCalendarMonths)
        assertEquals(2, BabyAgeCalculator.calculate(march10, LocalDate.of(2026, 5, 10))!!.completedCalendarMonths)
        // Day 85 after 2026-03-10 is 2026-06-03 -> 2 calendar months 24 days (not 12w1d / not 3 months!)
        assertEquals("2 μην. 24 ημ.", BabyAgeFormatter.formatSummaryAge(march10, LocalDate.of(2026, 6, 3)))
        assertEquals("2 μην. 30 ημ.", BabyAgeFormatter.formatSummaryAge(march10, LocalDate.of(2026, 6, 9)))
        assertEquals("3 μην.", BabyAgeFormatter.formatSummaryAge(march10, LocalDate.of(2026, 6, 10)))
        assertEquals("6 μην. 5 ημ.", BabyAgeFormatter.formatSummaryAge(march10, LocalDate.of(2026, 9, 15)))
        assertEquals("11 μην. 20 ημ.", BabyAgeFormatter.formatSummaryAge(march10, LocalDate.of(2027, 3, 2)))

        // Short months clamping: Jan 31 -> Feb 28 (non-leap) -> Mar 31 -> Apr 30
        val jan31NonLeap = LocalDate.of(2026, 1, 31)
        assertEquals(1, BabyAgeCalculator.calculate(jan31NonLeap, LocalDate.of(2026, 2, 28))!!.completedCalendarMonths)
        assertEquals(0, BabyAgeCalculator.calculate(jan31NonLeap, LocalDate.of(2026, 2, 28))!!.remainingMonthDays)
        assertEquals(2, BabyAgeCalculator.calculate(jan31NonLeap, LocalDate.of(2026, 3, 31))!!.completedCalendarMonths)
        assertEquals("3 μην.", BabyAgeFormatter.formatSummaryAge(jan31NonLeap, LocalDate.of(2026, 4, 30)))

        // Leap year clamping: 2024-01-31 -> 2024-02-28 (0m 28d), 2024-02-29 (1m 0d)
        val jan31Leap = LocalDate.of(2024, 1, 31)
        val feb28Leap = BabyAgeCalculator.calculate(jan31Leap, LocalDate.of(2024, 2, 28))!!
        assertEquals(0, feb28Leap.completedCalendarMonths)
        assertEquals(28, feb28Leap.remainingMonthDays)
        val feb29Leap = BabyAgeCalculator.calculate(jan31Leap, LocalDate.of(2024, 2, 29))!!
        assertEquals(1, feb29Leap.completedCalendarMonths)
        assertEquals(0, feb29Leap.remainingMonthDays)

        // Leap-day birth date: 2024-02-29 -> 2025-02-28 (1 έτος)
        val leapDob = LocalDate.of(2024, 2, 29)
        assertEquals("1 έτος", BabyAgeFormatter.formatSummaryAge(leapDob, LocalDate.of(2025, 2, 28)))
        assertEquals("1 έτος 3 μην.", BabyAgeFormatter.formatSummaryAge(leapDob, LocalDate.of(2025, 5, 29)))
        assertEquals("2 έτη", BabyAgeFormatter.formatSummaryAge(leapDob, LocalDate.of(2026, 2, 28)))
    }

    @Test
    fun `formatPeriodAgeRange handles single day, short ranges, cross-regime, and partial pre-birth`() {
        val dob = LocalDate.of(2026, 12, 10)
        assertEquals("ημ. 1", BabyAgeFormatter.formatPeriodAgeRange(dob, listOf(dob)))
        assertEquals("ημ. 1–5", BabyAgeFormatter.formatPeriodAgeRange(dob, listOf(dob, dob.plusDays(4))))
        assertEquals(
            "ημ. 1–5",
            BabyAgeFormatter.formatPeriodAgeRange(dob, listOf(dob.minusDays(3), dob, dob.plusDays(4))),
        )
        assertEquals(
            "ημ. 1 – 2 εβδ.",
            BabyAgeFormatter.formatPeriodAgeRange(dob, dob.minusDays(2), dob.plusDays(14)),
        )
        assertEquals(
            "6 εβδ. – 8 εβδ.",
            BabyAgeFormatter.formatPeriodAgeRange(dob, dob.plusDays(42), dob.plusDays(56)),
        )
    }

    @Test
    fun `calendar todayAgeLabel is strictly scoped to current month`() {
        val dob = LocalDate.of(2026, 11, 14)
        val today = LocalDate.of(2026, 12, 26)
        val profile = BabyProfile(name = "Μαρία", gender = BabyGender.GIRL, birthDate = dob, isOnboardingCompleted = true)
        val resolveWeight = ResolveWeightCarryForwardUseCase()

        val currentMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        assertTrue(currentMonthState.isCurrentMonth)
        assertEquals("6 εβδ.", currentMonthState.todayAgeLabel)
        assertEquals("6 εβδ.", currentMonthState.monthAgeSummaryLabel)
        assertEquals("ημ. 43", currentMonthState.cells.single { it.date == today }.displayContent.ageDayLabel)

        val previousMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 11),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        assertFalse(previousMonthState.isCurrentMonth)
        assertNull(previousMonthState.todayAgeLabel)
        assertEquals("ημ. 1 – 2 εβδ. 2 ημ.", previousMonthState.monthAgeSummaryLabel)
        assertNull(previousMonthState.cells.single { it.date == dob.minusDays(1) }.displayContent.ageDayLabel)
        assertEquals("ημ. 1", previousMonthState.cells.single { it.date == dob }.displayContent.ageDayLabel)

        val futureMonthState = buildCalendarUiState(
            month = YearMonth.of(2027, 1),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        assertNull(futureMonthState.todayAgeLabel)
        assertNull(futureMonthState.monthAgeSummaryLabel)
    }

    @Test
    fun `summary formatters and card models include age across day, month, selected dates, and chart`() {
        val dob = LocalDate.of(2026, 11, 14)
        val dayText = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                date = LocalDate.of(2026, 12, 26),
                feedingCount = 6,
                totalSupplementMl = 0,
                urineCount = 5,
                stoolCount = 2,
                weightDisplay = null,
                weightDelta = null,
                ageLabel = "6 εβδ.",
            ),
        )
        assertTrue(dayText.contains("• Ηλικία: 6 εβδ."))

        val preBirthText = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = null,
                date = dob.minusDays(1),
                feedingCount = 0,
                totalSupplementMl = 0,
                urineCount = 0,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
                isBeforeBirthDate = true,
            ),
        )
        assertTrue(preBirthText.contains("• Ηλικία: —"))

        val monthText = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Μαρία",
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 10,
                totalFeedings = 60,
                totalSupplementMl = 0,
                totalUrineCount = 40,
                totalStoolCount = 15,
                latestWeight = null,
                latestWeightDelta = null,
                ageLabel = "6 εβδ.",
                isCurrentMonthAge = true,
            ),
        )
        assertTrue(monthText.contains("• Ηλικία σήμερα: 6 εβδ."))

        val selectedSummary = BuildSelectedDatesSummaryUseCase().invoke(
            selectedDates = setOf(dob, dob.plusDays(4)),
            records = listOf(
                DayRecord(date = dob, feedingSlots = listOf(FeedingSlot(1L, dob, 60, FeedingType.BREAST))),
            ),
            priorActualWeightBeforeRange = null,
            birthDate = dob,
        )!!
        assertEquals("ημ. 1–5", selectedSummary.ageRangeLabel)
        val selectedText = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = "Μαρία", summary = selectedSummary),
        )
        assertTrue(selectedText.contains("• Ηλικία: ημ. 1–5"))

        val cardModel = DaySummaryCardRenderer.buildSelectedDatesSummaryCardModel(
            SelectedDatesShareSummaryInput(babyName = "Μαρία", summary = selectedSummary),
        )
        assertEquals("Ηλικία: ημ. 1–5", cardModel.ageLabel)

        val chartModel = ChartShareCardRenderer.buildChartShareCardModel(
            ChartShareInput(
                metric = TimeSeriesMetric.FEEDINGS,
                range = TimeSeriesRange.DAYS_7,
                referenceMonth = YearMonth.of(2026, 12),
                startDate = dob,
                endDate = dob.plusDays(6),
                points = emptyList(),
                summaryStats = MetricSummaryStats(),
                babyBirthDate = dob,
            ),
        )
        assertTrue(chartModel.dateRangeLabel.contains("ημ. 1–7"))
    }
}
