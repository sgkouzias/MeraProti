package com.dayone.app

import com.dayone.app.domain.formatter.BabyTitleFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingBreakdownItem
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.ResolvedDaySummary
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.calendar.CalendarDayCell
import com.dayone.app.ui.calendar.CalendarViewModel
import com.dayone.app.ui.calendar.buildCalendarCellDisplayContent
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.ui.util.GreekFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CalendarDayOneTest {

    private val resolveWeight = ResolveWeightCarryForwardUseCase()

    @Test
    fun `marks exact birth date cell as DayOne and preserves daily record summaries`() {
        val birthDate = LocalDate.of(2026, 12, 10)
        val today = LocalDate.of(2026, 12, 14)
        val profile = BabyProfile(
            name = "Μαρία",
            gender = BabyGender.GIRL,
            birthDate = birthDate,
            isOnboardingCompleted = true,
        )
        val birthDayRecord = DayRecord(
            date = birthDate,
            urineCount = 3,
            stoolCount = 1,
            weightGrams = 3250f,
            isActualWeightMeasurement = true,
            feedingSlots = listOf(
                FeedingSlot(1L, birthDate, 90, FeedingType.BREAST),
                FeedingSlot(2L, birthDate, 270, FeedingType.MIXED, amountMl = 25),
            ),
        )

        val state = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = today,
            records = listOf(birthDayRecord),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )

        assertEquals("Ημερολόγιο της Μαρίας", state.calendarSubtitle)

        val dayOneCells = state.cells.filter { it.isDayOne }
        assertEquals(1, dayOneCells.size)
        val dayOneCell = dayOneCells.single()
        assertEquals(birthDate, dayOneCell.date)
        assertFalse(dayOneCell.isToday)
        assertEquals(2, dayOneCell.summary?.feedingCount)
        assertEquals(25, dayOneCell.summary?.supplementMl)
        assertEquals(3250f, dayOneCell.summary?.weightDisplay?.grams)

        // Padding cells and other days must not be DayOne
        assertTrue(state.cells.filter { it.date == null }.none { it.isDayOne })
        assertEquals(today, state.cells.single { it.isToday }.date)
    }

    @Test
    fun `marks cell as both DayOne and today when birth date equals today`() {
        val birthDate = LocalDate.of(2026, 12, 14)
        val profile = BabyProfile(
            name = "Νίκος",
            gender = BabyGender.BOY,
            birthDate = birthDate,
            isOnboardingCompleted = true,
        )

        val state = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = birthDate,
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )

        assertEquals("Ημερολόγιο του Νίκου", state.calendarSubtitle)
        val target = state.cells.single { it.date == birthDate }
        assertTrue(target.isDayOne)
        assertTrue(target.isToday)
    }

    @Test
    fun `no DayOne cell when displayed month differs or birthDate is null`() {
        val profileWithBirth = BabyProfile(
            name = "Νίκος",
            gender = BabyGender.BOY,
            birthDate = LocalDate.of(2026, 11, 20),
            isOnboardingCompleted = true,
        )
        val differentMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 14),
            records = emptyList(),
            priorWeight = null,
            babyProfile = profileWithBirth,
            resolveWeightCarryForward = resolveWeight,
        )
        assertTrue(differentMonthState.cells.none { it.isDayOne })

        val noBirthState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 14),
            records = emptyList(),
            priorWeight = null,
            babyProfile = BabyProfile(name = "", gender = null, birthDate = null),
            resolveWeightCarryForward = resolveWeight,
        )
        assertEquals(BabyTitleFormatter.DEFAULT_TITLE, noBirthState.calendarSubtitle)
        assertTrue(noBirthState.cells.none { it.isDayOne })
    }

    @Test
    fun `handles leap day birth date accurately across leap and non-leap years`() {
        val leapBirth = LocalDate.of(2024, 2, 29)
        val profile = BabyProfile(
            name = "Ελένη",
            gender = BabyGender.GIRL,
            birthDate = leapBirth,
            isOnboardingCompleted = true,
        )

        val feb2024 = buildCalendarUiState(
            month = YearMonth.of(2024, 2),
            today = LocalDate.of(2024, 3, 1),
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        assertEquals(leapBirth, feb2024.cells.single { it.isDayOne }.date)

        val feb2025 = buildCalendarUiState(
            month = YearMonth.of(2025, 2),
            today = LocalDate.of(2025, 2, 15),
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        assertTrue(feb2025.cells.none { it.isDayOne })
    }

    @Test
    fun `repository persists and updates baby profile`() = runTest {
        val repo = FakeDayOneRepository()
        assertNull(repo.getBabyProfile())
        assertNull(repo.observeBabyProfile().first())

        val initial = BabyProfile(
            name = "Γιάννης",
            gender = BabyGender.BOY,
            birthDate = LocalDate.of(2026, 12, 1),
            isOnboardingCompleted = true,
        )
        repo.saveBabyProfile(initial)
        assertEquals(initial, repo.getBabyProfile())
        assertEquals(initial, repo.observeBabyProfile().first())

        val updated = initial.copy(name = "Μάρκος", birthDate = LocalDate.of(2026, 12, 2))
        repo.saveBabyProfile(updated)
        assertEquals(updated, repo.observeBabyProfile().first())
    }

    @Test
    fun `december 14 cell displays feedings, supplement ml, and actual weight together`() {
        val dec14 = LocalDate.of(2026, 12, 14)
        val record = DayRecord(
            date = dec14,
            urineCount = 5,
            stoolCount = 2,
            weightGrams = 3450f,
            isActualWeightMeasurement = true,
            feedingSlots = listOf(
                FeedingSlot(1L, dec14, 120, FeedingType.MIXED, amountMl = 95),
                FeedingSlot(2L, dec14, 360, FeedingType.MIXED, amountMl = 90),
                FeedingSlot(3L, dec14, 600, FeedingType.SUPPLEMENT, amountMl = 100),
            ),
        )

        val state = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = dec14,
            records = listOf(record),
            priorWeight = null,
            babyProfile = BabyProfile(
                name = "Νίκος",
                gender = BabyGender.BOY,
                birthDate = LocalDate.of(2026, 12, 10),
                isOnboardingCompleted = true,
            ),
            resolveWeightCarryForward = resolveWeight,
        )

        val dec14Cell = state.cells.single { it.date == dec14 }
        val display = buildCalendarCellDisplayContent(dec14Cell)

        assertFalse(display.showDayOneBadge)
        assertEquals("3 θηλ.", display.feedingsLabel)
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 1),
                FeedingBreakdownItem(FeedingType.MIXED, 2),
            ),
            display.feedingsBreakdownItems,
        )
        assertEquals("285ml", display.supplementLabel)
        assertEquals("95ml/θηλ.", display.supplementPerFeedingLabel)
        assertEquals(GreekFormatters.formatWeightKgCompact(3450f), display.weightLabel)
        assertTrue(display.accessibilityDescription!!.contains("Θηλασμοί: 3 (1 συμπλήρωμα, 2 μικτοί)"))
    }

    @Test
    fun `dayOne cell with mixed feeding, supplement ml, and actual weight keeps all five indicators`() {
        val birthDate = LocalDate.of(2026, 12, 14)
        val record = DayRecord(
            date = birthDate,
            weightGrams = 3280f,
            isActualWeightMeasurement = true,
            feedingSlots = listOf(
                FeedingSlot(1L, birthDate, 480, FeedingType.MIXED, amountMl = 40),
                FeedingSlot(2L, birthDate, 720, FeedingType.BREAST),
            ),
        )

        val state = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = birthDate,
            records = listOf(record),
            priorWeight = null,
            babyProfile = BabyProfile(
                name = "Μαρία",
                gender = BabyGender.GIRL,
                birthDate = birthDate,
                isOnboardingCompleted = true,
            ),
            resolveWeightCarryForward = resolveWeight,
        )

        val cell = state.cells.single { it.date == birthDate }
        val display = buildCalendarCellDisplayContent(cell)

        assertTrue(display.showDayOneBadge)
        assertEquals(5, display.visibleIndicatorCount)
        assertEquals("2 θηλ.", display.feedingsLabel)
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 1),
                FeedingBreakdownItem(FeedingType.MIXED, 1),
            ),
            display.feedingsBreakdownItems,
        )
        assertEquals("40ml", display.supplementLabel)
        assertEquals("20ml/θηλ.", display.supplementPerFeedingLabel)
        assertEquals(GreekFormatters.formatWeightKgCompact(3280f), display.weightLabel)
        assertTrue(display.accessibilityDescription!!.contains("Θηλασμοί: 2 (1 μητρικό, 1 μικτός)"))
    }

    @Test
    fun `hasDayOneInMonth reflects birth month and empty birth date adds zero metric rows`() {
        val birthDate = LocalDate.of(2026, 12, 10)
        val profile = BabyProfile(
            name = "Μαρία",
            gender = BabyGender.GIRL,
            birthDate = birthDate,
            isOnboardingCompleted = true,
        )
        val birthMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 14),
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        assertTrue(birthMonthState.hasDayOneInMonth)
        val birthCellDisplay = birthMonthState.cells.single { it.isDayOne }.displayContent
        assertTrue(birthCellDisplay.showDayOneBadge)
        assertEquals(0, birthCellDisplay.visibleIndicatorCount)

        val otherMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 11),
            today = LocalDate.of(2026, 12, 14),
            records = emptyList(),
            priorWeight = null,
            babyProfile = profile,
            resolveWeightCarryForward = resolveWeight,
        )
        assertFalse(otherMonthState.hasDayOneInMonth)

        val noBirthState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 14),
            records = emptyList(),
            priorWeight = null,
            babyProfile = BabyProfile(),
            resolveWeightCarryForward = resolveWeight,
        )
        assertFalse(noBirthState.hasDayOneInMonth)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `DayEntryViewModel marks isBirthDate true only on baby birth date`() {
        val testDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val birthDate = LocalDate.of(2026, 12, 10)
                val repo = FakeDayOneRepository()
                repo.saveBabyProfile(
                    BabyProfile(
                        name = "Ελένη",
                        gender = BabyGender.GIRL,
                        birthDate = birthDate,
                        isOnboardingCompleted = true,
                    ),
                )
                val vm = DayEntryViewModel(
                    initialDate = birthDate,
                    repository = repo,
                    manageFeedingSlot = ManageFeedingSlotUseCase(repo),
                    saveDayRecord = SaveDayRecordUseCase(repo),
                    resolveWeightCarryForward = resolveWeight,
                )
                assertTrue(vm.uiState.value.isBirthDate)

                vm.onSelectDate(birthDate.plusDays(1))
                assertFalse(vm.uiState.value.isBirthDate)

                vm.onSelectDate(birthDate)
                assertTrue(vm.uiState.value.isBirthDate)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `subsequent day with carried-forward weight shows supplement ml without actual weight label`() {
        val dec14 = LocalDate.of(2026, 12, 14)
        val dec15 = LocalDate.of(2026, 12, 15)
        val dec14Record = DayRecord(
            date = dec14,
            weightGrams = 3450f,
            isActualWeightMeasurement = true,
        )
        val dec15Record = DayRecord(
            date = dec15,
            weightGrams = null,
            isActualWeightMeasurement = false,
            feedingSlots = listOf(
                FeedingSlot(1L, dec15, 300, FeedingType.SUPPLEMENT, amountMl = 120),
            ),
        )

        val state = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = dec15,
            records = listOf(dec14Record, dec15Record),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )

        val dec15Cell = state.cells.single { it.date == dec15 }
        val display = buildCalendarCellDisplayContent(dec15Cell)

        assertEquals("1 θηλ.", display.feedingsLabel)
        assertEquals(
            listOf(FeedingBreakdownItem(FeedingType.SUPPLEMENT, 1)),
            display.feedingsBreakdownItems,
        )
        assertEquals("120ml", display.supplementLabel)
        assertEquals("120ml/θηλ.", display.supplementPerFeedingLabel)
        assertNull(display.weightLabel)
    }

    @Test
    fun `calendar cell displays compact KPI when positive and hides it when zero or no feedings`() {
        val dec10 = LocalDate.of(2026, 12, 10)
        val dec11 = LocalDate.of(2026, 12, 11)
        val dec12 = LocalDate.of(2026, 12, 12)
        val dec13 = LocalDate.of(2026, 12, 13)

        val decimalKpiRecord = DayRecord(
            date = dec10,
            feedingSlots = List(8) { index ->
                FeedingSlot(
                    id = index + 1L,
                    dayDate = dec10,
                    timeMinutesOfDay = index * 180,
                    feedingType = FeedingType.MIXED,
                    amountMl = if (index == 0) 310 else 0,
                )
            },
        )
        val integerKpiRecord = DayRecord(
            date = dec11,
            feedingSlots = List(8) { index ->
                FeedingSlot(
                    id = index + 10L,
                    dayDate = dec11,
                    timeMinutesOfDay = index * 180,
                    feedingType = FeedingType.MIXED,
                    amountMl = if (index == 0) 272 else 0,
                )
            },
        )
        val breastOnlyRecord = DayRecord(
            date = dec12,
            feedingSlots = listOf(
                FeedingSlot(20L, dec12, 120, FeedingType.BREAST),
                FeedingSlot(21L, dec12, 360, FeedingType.BREAST, amountMl = 0),
            ),
        )
        val diapersOnlyRecord = DayRecord(
            date = dec13,
            urineCount = 4,
            stoolCount = 1,
            feedingSlots = emptyList(),
        )

        val state = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = dec13,
            records = listOf(decimalKpiRecord, integerKpiRecord, breastOnlyRecord, diapersOnlyRecord),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )

        // 310 / 8 = 38.75 -> 38,8ml/θηλ.
        val dec10Display = buildCalendarCellDisplayContent(state.cells.single { it.date == dec10 })
        assertEquals(
            listOf(FeedingBreakdownItem(FeedingType.MIXED, 8)),
            dec10Display.feedingsBreakdownItems,
        )
        assertEquals("38,8ml/θηλ.", dec10Display.supplementPerFeedingLabel)

        // 272 / 8 = 34 -> 34ml/θηλ.
        val dec11Display = buildCalendarCellDisplayContent(state.cells.single { it.date == dec11 })
        assertEquals(
            listOf(FeedingBreakdownItem(FeedingType.MIXED, 8)),
            dec11Display.feedingsBreakdownItems,
        )
        assertEquals("34ml/θηλ.", dec11Display.supplementPerFeedingLabel)

        // >0 feedings, 0 ml -> hidden
        val dec12Display = buildCalendarCellDisplayContent(state.cells.single { it.date == dec12 })
        assertEquals("2 θηλ.", dec12Display.feedingsLabel)
        assertEquals(
            listOf(FeedingBreakdownItem(FeedingType.BREAST, 2)),
            dec12Display.feedingsBreakdownItems,
        )
        assertNull(dec12Display.supplementLabel)
        assertNull(dec12Display.supplementPerFeedingLabel)

        // 0 feedings, 0 ml -> hidden
        val dec13Display = buildCalendarCellDisplayContent(state.cells.single { it.date == dec13 })
        assertNull(dec13Display.feedingsLabel)
        assertTrue(dec13Display.feedingsBreakdownItems.isEmpty())
        assertNull(dec13Display.supplementLabel)
        assertNull(dec13Display.supplementPerFeedingLabel)

        // Defensive check: 0 feedings with non-zero ml must not divide by zero or show KPI
        val zeroFeedingsWithMl = CalendarDayCell(
            date = LocalDate.of(2026, 12, 14),
            summary = ResolvedDaySummary(
                date = LocalDate.of(2026, 12, 14),
                feedingCount = 0,
                hasBreastMilk = false,
                supplementMl = 60,
                urineCount = 0,
                stoolCount = 0,
                weightDisplay = null,
                hasAnyLoggedData = true,
            ),
        )
        assertNull(buildCalendarCellDisplayContent(zeroFeedingsWithMl).supplementPerFeedingLabel)

        // Padding cell with null summary -> hidden
        val paddingDisplay = buildCalendarCellDisplayContent(CalendarDayCell(date = null, summary = null))
        assertTrue(paddingDisplay.feedingsBreakdownItems.isEmpty())
        assertNull(paddingDisplay.supplementPerFeedingLabel)
    }

    @Test
    fun `showTodayAction is false in current month and true in other months including cross-year`() {
        val today = LocalDate.of(2026, 12, 17)

        val currentMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )
        assertTrue(currentMonthState.isCurrentMonth)
        assertFalse(currentMonthState.showTodayAction)

        val previousMonthState = buildCalendarUiState(
            month = YearMonth.of(2026, 11),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )
        assertFalse(previousMonthState.isCurrentMonth)
        assertTrue(previousMonthState.showTodayAction)

        val nextMonthCrossYearState = buildCalendarUiState(
            month = YearMonth.of(2027, 1),
            today = today,
            records = emptyList(),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )
        assertFalse(nextMonthCrossYearState.isCurrentMonth)
        assertTrue(nextMonthCrossYearState.showTodayAction)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `CalendarViewModel toggles Today action across months and jumps back to today cleanly`() {
        val testDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val fixedToday = LocalDate.of(2026, 12, 17)
                val repo = FakeDayOneRepository()
                val vm = CalendarViewModel(
                    repository = repo,
                    resolveWeightCarryForward = resolveWeight,
                    todayProvider = { fixedToday },
                )
                val collectJob = backgroundScope.launch { vm.uiState.collect() }

                assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
                assertTrue(vm.uiState.value.isCurrentMonth)
                assertFalse(vm.uiState.value.showTodayAction)
                assertEquals(fixedToday, vm.uiState.value.cells.single { it.isToday }.date)

                vm.onPreviousMonth()
                assertEquals(YearMonth.of(2026, 11), vm.uiState.value.displayedMonth)
                assertFalse(vm.uiState.value.isCurrentMonth)
                assertTrue(vm.uiState.value.showTodayAction)
                assertTrue(vm.uiState.value.cells.none { it.isToday })

                vm.onGoToToday()
                assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
                assertTrue(vm.uiState.value.isCurrentMonth)
                assertFalse(vm.uiState.value.showTodayAction)
                assertEquals(fixedToday, vm.uiState.value.cells.single { it.isToday }.date)
                assertFalse(vm.uiState.value.isSelectionMode)
                assertTrue(vm.uiState.value.selectedDates.isEmpty())

                vm.onNextMonth()
                assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)
                assertTrue(vm.uiState.value.showTodayAction)

                vm.onGoToToday()
                assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
                assertFalse(vm.uiState.value.showTodayAction)
                assertEquals(fixedToday, vm.uiState.value.cells.single { it.isToday }.date)

                collectJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `buildCalendarUiState reuses unchanged CalendarDayCell references when one day changes`() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 18)
        val d10 = LocalDate.of(2026, 12, 10)
        val d12 = LocalDate.of(2026, 12, 12)
        val initialRecords = listOf(
            DayRecord(
                date = d10,
                urineCount = 4,
                stoolCount = 1,
                feedingSlots = listOf(
                    FeedingSlot(1L, d10, 60, FeedingType.BREAST),
                    FeedingSlot(2L, d10, 240, FeedingType.MIXED, amountMl = 40),
                ),
            ),
        )
        val initialState = buildCalendarUiState(
            month = month,
            today = today,
            records = initialRecords,
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )

        val updatedRecords = initialRecords + DayRecord(
            date = d12,
            urineCount = 3,
            stoolCount = 1,
            feedingSlots = listOf(
                FeedingSlot(3L, d12, 90, FeedingType.SUPPLEMENT, amountMl = 60),
            ),
        )
        val updatedState = buildCalendarUiState(
            month = month,
            today = today,
            records = updatedRecords,
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
            previousState = initialState,
        )

        assertEquals(initialState.cells.size, updatedState.cells.size)
        for (i in initialState.cells.indices) {
            val prev = initialState.cells[i]
            val next = updatedState.cells[i]
            if (next.date == d12) {
                assertNotSame(prev, next)
                assertEquals(1, next.summary?.feedingCount)
                assertEquals(60, next.summary?.supplementMl)
                assertEquals("1 θηλ.", next.displayContent.feedingsLabel)
                assertEquals(
                    listOf(FeedingBreakdownItem(FeedingType.SUPPLEMENT, 1)),
                    next.displayContent.feedingsBreakdownItems,
                )
                assertEquals("60ml", next.displayContent.styledSupplement?.text)
            } else {
                assertSame("Cell at index $i (date=${next.date}) should be reused", prev, next)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `CalendarViewModel caches unchanged cells on single-day update and keeps list identity without selection`() {
        val testDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val fixedToday = LocalDate.of(2026, 12, 18)
                val repo = FakeDayOneRepository()
                val vm = CalendarViewModel(
                    repository = repo,
                    resolveWeightCarryForward = resolveWeight,
                    todayProvider = { fixedToday },
                )
                val collectJob = backgroundScope.launch { vm.uiState.collect() }

                val initialState = vm.uiState.value
                val initialCells = initialState.cells

                // Re-emitting equivalent profile/state with empty selection should preserve cell list identity
                assertTrue(initialState.selectedDates.isEmpty())
                assertFalse(initialState.isSelectionMode)

                val changedDate = LocalDate.of(2026, 12, 18)
                repo.addFeedingSlot(
                    FeedingSlot(
                        id = 0L,
                        dayDate = changedDate,
                        timeMinutesOfDay = 180,
                        feedingType = FeedingType.MIXED,
                        amountMl = 50,
                    ),
                )

                val updatedState = vm.uiState.value
                assertEquals(1, updatedState.monthTotalFeedings)
                assertEquals(50, updatedState.monthTotalSupplementMl)
                for (i in initialCells.indices) {
                    val prev = initialCells[i]
                    val next = updatedState.cells[i]
                    if (next.date == changedDate) {
                        assertNotSame(prev, next)
                        assertEquals("50ml", next.displayContent.styledSupplement?.text)
                    } else {
                        assertSame("Unchanged cell ${next.date} should keep reference", prev, next)
                    }
                }

                // Toggling selection on a single day should only copy that one cell
                val cellsBeforeSelection = updatedState.cells
                val selectedDate = LocalDate.of(2026, 12, 10)
                vm.onStartSelectionWithDate(selectedDate)
                val selectedState = vm.uiState.value
                for (i in cellsBeforeSelection.indices) {
                    val prev = cellsBeforeSelection[i]
                    val next = selectedState.cells[i]
                    if (next.date == selectedDate) {
                        assertNotSame(prev, next)
                        assertTrue(next.isSelected)
                    } else {
                        assertSame("Unselected cell ${next.date} should keep reference", prev, next)
                    }
                }

                collectJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `mixedFeedingCount and display styling handle zero, single, multiple, and two-digit counts`() {
        val dec1 = LocalDate.of(2026, 12, 1)
        val dec2 = LocalDate.of(2026, 12, 2)
        val dec3 = LocalDate.of(2026, 12, 3)

        val zeroMixedRecord = DayRecord(
            date = dec1,
            feedingSlots = listOf(
                FeedingSlot(1L, dec1, 60, FeedingType.BREAST),
                FeedingSlot(2L, dec1, 180, FeedingType.SUPPLEMENT, amountMl = 45),
            ),
        )
        val singleMixedRecord = DayRecord(
            date = dec2,
            feedingSlots = listOf(
                FeedingSlot(3L, dec2, 60, FeedingType.BREAST),
                FeedingSlot(4L, dec2, 180, FeedingType.MIXED, amountMl = 30),
                FeedingSlot(5L, dec2, 300, FeedingType.SUPPLEMENT, amountMl = 50),
            ),
        )
        val tenMixedRecord = DayRecord(
            date = dec3,
            feedingSlots = List(10) { idx ->
                FeedingSlot(10L + idx, dec3, idx * 60, FeedingType.MIXED, amountMl = 20)
            } + listOf(
                FeedingSlot(30L, dec3, 700, FeedingType.BREAST),
                FeedingSlot(31L, dec3, 800, FeedingType.SUPPLEMENT, amountMl = 40),
            ),
        )

        assertEquals(0, zeroMixedRecord.mixedFeedingCount)
        assertEquals(1, singleMixedRecord.mixedFeedingCount)
        assertEquals(10, tenMixedRecord.mixedFeedingCount)

        val state = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = dec3,
            records = listOf(zeroMixedRecord, singleMixedRecord, tenMixedRecord),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )

        val dec1Display = state.cells.single { it.date == dec1 }.displayContent
        assertEquals("2 θηλ.", dec1Display.feedingsLabel)
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 1),
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 1),
            ),
            dec1Display.feedingsBreakdownItems,
        )

        val dec2Display = state.cells.single { it.date == dec2 }.displayContent
        assertEquals("3 θηλ.", dec2Display.feedingsLabel)
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 1),
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 1),
                FeedingBreakdownItem(FeedingType.MIXED, 1),
            ),
            dec2Display.feedingsBreakdownItems,
        )

        val dec3Display = state.cells.single { it.date == dec3 }.displayContent
        assertEquals("12 θηλ.", dec3Display.feedingsLabel)
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 1),
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 1),
                FeedingBreakdownItem(FeedingType.MIXED, 10),
            ),
            dec3Display.feedingsBreakdownItems,
        )
        assertTrue(
            dec3Display.accessibilityDescription!!.contains("Θηλασμοί: 12 (1 μητρικό, 1 συμπλήρωμα, 10 μικτοί)"),
        )
    }

    @Test
    fun `buildCalendarUiState invalidates only changed cell when feedingType switches to MIXED with same count and ml`() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 18)
        val d15 = LocalDate.of(2026, 12, 15)

        val initialState = buildCalendarUiState(
            month = month,
            today = today,
            records = listOf(
                DayRecord(
                    date = d15,
                    feedingSlots = listOf(
                        FeedingSlot(1L, d15, 120, FeedingType.SUPPLEMENT, amountMl = 50),
                    ),
                ),
            ),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
        )
        assertEquals(0, initialState.cells.single { it.date == d15 }.summary?.mixedFeedingCount)
        assertEquals(
            listOf(FeedingBreakdownItem(FeedingType.SUPPLEMENT, 1)),
            initialState.cells.single { it.date == d15 }.displayContent.feedingsBreakdownItems,
        )

        val updatedState = buildCalendarUiState(
            month = month,
            today = today,
            records = listOf(
                DayRecord(
                    date = d15,
                    feedingSlots = listOf(
                        FeedingSlot(1L, d15, 120, FeedingType.MIXED, amountMl = 50),
                    ),
                ),
            ),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
            previousState = initialState,
        )

        for (i in initialState.cells.indices) {
            val prev = initialState.cells[i]
            val next = updatedState.cells[i]
            if (next.date == d15) {
                assertNotSame(prev, next)
                assertEquals(1, next.summary?.feedingCount)
                assertEquals(1, next.summary?.mixedFeedingCount)
                assertEquals(50, next.summary?.supplementMl)
                assertEquals("1 θηλ.", next.displayContent.feedingsLabel)
                assertEquals(
                    listOf(FeedingBreakdownItem(FeedingType.MIXED, 1)),
                    next.displayContent.feedingsBreakdownItems,
                )
                assertTrue(next.displayContent.accessibilityDescription!!.contains("Θηλασμοί: 1 (1 μικτός)"))
            } else {
                assertSame("Unchanged cell ${next.date} should be reused", prev, next)
            }
        }
    }
}
