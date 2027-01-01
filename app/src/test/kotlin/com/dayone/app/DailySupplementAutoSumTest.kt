package com.dayone.app

import com.dayone.app.data.local.entity.DayRecordEntity
import com.dayone.app.data.local.entity.DayRecordWithSlots
import com.dayone.app.data.local.entity.FeedingSlotEntity
import com.dayone.app.data.mapper.toDomain
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.domain.usecase.BuildTimeSeriesUseCase
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.ui.calendar.CalendarViewModel
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.timeseries.TimeSeriesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class DailySupplementAutoSumTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `DayRecord derives supplementMl from feeding slots treating null and zero as 0`() {
        val date = LocalDate.of(2026, 12, 13)

        val emptyRecord = DayRecord(date = date)
        assertEquals(0, emptyRecord.supplementMl)

        val nullAndZeroSlots = DayRecord(
            date = date,
            feedingSlots = listOf(
                FeedingSlot(1L, date, 137, FeedingType.BREAST, amountMl = null),
                FeedingSlot(2L, date, 403, FeedingType.MIXED, amountMl = 0),
            ),
        )
        assertEquals(0, nullAndZeroSlots.supplementMl)

        val mixedSlots = DayRecord(
            date = date,
            feedingSlots = listOf(
                FeedingSlot(1L, date, 137, FeedingType.SUPPLEMENT, amountMl = 30),
                FeedingSlot(2L, date, 403, FeedingType.BREAST, amountMl = null),
                FeedingSlot(3L, date, 615, FeedingType.MIXED, amountMl = 60),
            ),
        )
        assertEquals(90, mixedSlots.supplementMl)
    }

    @Test
    fun `DayRecordWithSlots toDomain ignores stale entity supplementMl and sums slot amounts`() {
        val date = LocalDate.of(2026, 12, 13)
        val relation = DayRecordWithSlots(
            dayRecord = DayRecordEntity(
                date = date.toString(),
                supplementMl = 999,
            ),
            slots = listOf(
                FeedingSlotEntity(
                    id = 1L,
                    dayDate = date.toString(),
                    timeMinutesOfDay = 137,
                    feedingType = FeedingType.SUPPLEMENT.name,
                    amountMl = 45,
                ),
                FeedingSlotEntity(
                    id = 2L,
                    dayDate = date.toString(),
                    timeMinutesOfDay = 403,
                    feedingType = FeedingType.BREAST.name,
                    amountMl = null,
                ),
                FeedingSlotEntity(
                    id = 3L,
                    dayDate = date.toString(),
                    timeMinutesOfDay = 725,
                    feedingType = FeedingType.MIXED.name,
                    amountMl = 35,
                ),
            ),
        )

        val domain = relation.toDomain()
        assertEquals(80, domain.supplementMl)
    }

    @Test
    fun `adding updating and deleting slots immediately updates DayEntry Calendar and TimeSeries`() =
        runTest(testDispatcher) {
            val today = LocalDate.of(2026, 12, 13)
            val fixedClock = Clock.fixed(
                today.atTime(23, 59).toInstant(ZoneOffset.UTC),
                ZoneOffset.UTC,
            )
            val repo = FakeDayOneRepository()
            val validator = DayOneValidator(fixedClock)
            val manageSlot = ManageFeedingSlotUseCase(repo, validator)
            val saveDayRecord = SaveDayRecordUseCase(repo, validator)
            val resolveWeight = ResolveWeightCarryForwardUseCase()
            val buildTimeSeries = BuildTimeSeriesUseCase(resolveWeight)

            val dayEntryVm = DayEntryViewModel(
                initialDate = today,
                repository = repo,
                manageFeedingSlot = manageSlot,
                saveDayRecord = saveDayRecord,
                resolveWeightCarryForward = resolveWeight,
                clock = fixedClock,
            )
            val calendarVm = CalendarViewModel(
                repository = repo,
                resolveWeightCarryForward = resolveWeight,
                todayProvider = { today },
            )
            val timeSeriesVm = TimeSeriesViewModel(
                initialReferenceMonth = YearMonth.from(today),
                repository = repo,
                buildTimeSeries = buildTimeSeries,
                clock = fixedClock,
            )

            val calJob = backgroundScope.launch { calendarVm.uiState.collect() }
            val tsJob = backgroundScope.launch { timeSeriesVm.uiState.collect() }

            timeSeriesVm.onSelectMetric(TimeSeriesMetric.SUPPLEMENT_ML)
            timeSeriesVm.onSelectRange(TimeSeriesRange.SELECTED_MONTH)

            fun calendarTodaySupplementMl(): Int =
                calendarVm.uiState.value.cells.first { it.date == today }.summary!!.supplementMl

            fun calendarTodayFeedingsCount(): Int =
                calendarVm.uiState.value.cells.first { it.date == today }.summary!!.feedingCount

            fun timeSeriesTodaySupplementMl(): Float =
                timeSeriesVm.uiState.value.points.first { it.date == today }.value!!

            assertEquals(0, dayEntryVm.uiState.value.totalSupplementMl)
            assertEquals(0, calendarTodaySupplementMl())
            assertEquals(0, calendarVm.uiState.value.monthTotalSupplementMl)
            assertEquals(0f, timeSeriesTodaySupplementMl())

            // 1. Add slot at exact time 02:17 (137 min) with 60 ml
            dayEntryVm.onOpenAddSlotDialog()
            dayEntryVm.onSaveSlot(
                timeMinutesOfDay = 2 * 60 + 17,
                feedingType = FeedingType.SUPPLEMENT,
                amountMlRaw = "60",
                note = "",
            )

            assertNull(dayEntryVm.uiState.value.validationMessage)
            assertEquals(60, dayEntryVm.uiState.value.totalSupplementMl)
            assertEquals(137, dayEntryVm.uiState.value.feedingSlots.first().timeMinutesOfDay)
            assertEquals(60, calendarTodaySupplementMl())
            assertEquals(60, calendarVm.uiState.value.monthTotalSupplementMl)
            assertEquals(60f, timeSeriesTodaySupplementMl())

            // 2. Add slot at exact time 06:43 (403 min) with empty/null ml -> total remains 60
            dayEntryVm.onOpenAddSlotDialog()
            dayEntryVm.onSaveSlot(
                timeMinutesOfDay = 6 * 60 + 43,
                feedingType = FeedingType.BREAST,
                amountMlRaw = "",
                note = "",
            )

            assertNull(dayEntryVm.uiState.value.validationMessage)
            assertEquals(2, dayEntryVm.uiState.value.feedingSlots.size)
            assertEquals(2, calendarTodayFeedingsCount())
            assertNull(dayEntryVm.uiState.value.validationMessage)
            assertEquals(60, dayEntryVm.uiState.value.totalSupplementMl)
            assertEquals(60, calendarTodaySupplementMl())
            assertEquals(60f, timeSeriesTodaySupplementMl())

            // 3. Edit slot 1 (60 -> 45) and slot 2 (null -> 30) -> total becomes 75
            val slot1 = dayEntryVm.uiState.value.feedingSlots[0]
            dayEntryVm.onOpenEditSlotDialog(slot1)
            dayEntryVm.onSaveSlot(
                timeMinutesOfDay = slot1.timeMinutesOfDay,
                feedingType = FeedingType.MIXED,
                amountMlRaw = "45",
                note = "",
            )
            val slot2 = dayEntryVm.uiState.value.feedingSlots[1]
            dayEntryVm.onOpenEditSlotDialog(slot2)
            dayEntryVm.onSaveSlot(
                timeMinutesOfDay = slot2.timeMinutesOfDay,
                feedingType = FeedingType.MIXED,
                amountMlRaw = "30",
                note = "",
            )

            assertEquals(75, dayEntryVm.uiState.value.totalSupplementMl)
            assertEquals(75, calendarTodaySupplementMl())
            assertEquals(75, calendarVm.uiState.value.monthTotalSupplementMl)
            assertEquals(75f, timeSeriesTodaySupplementMl())

            // 4. Delete slot 1 -> total becomes 30
            dayEntryVm.onDeleteSlot(slot1.id)

            assertEquals(30, dayEntryVm.uiState.value.totalSupplementMl)
            assertEquals(30, calendarTodaySupplementMl())
            assertEquals(30, calendarVm.uiState.value.monthTotalSupplementMl)
            assertEquals(30f, timeSeriesTodaySupplementMl())

            // 5. Delete slot 2 -> total becomes 0
            dayEntryVm.onDeleteSlot(slot2.id)

            assertEquals(0, dayEntryVm.uiState.value.totalSupplementMl)
            assertEquals(0, calendarTodaySupplementMl())
            assertEquals(0, calendarVm.uiState.value.monthTotalSupplementMl)
            assertEquals(0f, timeSeriesTodaySupplementMl())

            calJob.cancel()
            tsJob.cancel()
        }

    @Test
    fun `DayEntryViewModel allows more than 10 slots and updates Calendar and TimeSeries`() =
        runTest(testDispatcher) {
            val today = LocalDate.of(2026, 12, 13)
            val fixedClock = Clock.fixed(
                today.atTime(23, 59).toInstant(ZoneOffset.UTC),
                ZoneOffset.UTC,
            )
            val repo = FakeDayOneRepository()
            val validator = DayOneValidator(fixedClock)
            val manageSlot = ManageFeedingSlotUseCase(repo, validator)
            val saveDayRecord = SaveDayRecordUseCase(repo, validator)
            val resolveWeight = ResolveWeightCarryForwardUseCase()
            val buildTimeSeries = BuildTimeSeriesUseCase(resolveWeight)

            val dayEntryVm = DayEntryViewModel(
                initialDate = today,
                repository = repo,
                manageFeedingSlot = manageSlot,
                saveDayRecord = saveDayRecord,
                resolveWeightCarryForward = resolveWeight,
                clock = fixedClock,
            )
            val calendarVm = CalendarViewModel(
                repository = repo,
                resolveWeightCarryForward = resolveWeight,
                todayProvider = { today },
            )
            val timeSeriesVm = TimeSeriesViewModel(
                initialReferenceMonth = YearMonth.from(today),
                repository = repo,
                buildTimeSeries = buildTimeSeries,
                clock = fixedClock,
            )

            val calJob = backgroundScope.launch { calendarVm.uiState.collect() }
            val tsJob = backgroundScope.launch { timeSeriesVm.uiState.collect() }

            timeSeriesVm.onSelectMetric(TimeSeriesMetric.FEEDINGS)
            timeSeriesVm.onSelectRange(TimeSeriesRange.SELECTED_MONTH)

            var expectedMl = 0
            repeat(12) { idx ->
                dayEntryVm.onOpenAddSlotDialog()
                assertTrue(dayEntryVm.uiState.value.isSlotDialogOpen)
                val ml = if (idx % 2 == 0) "" else "25"
                if (ml.isNotEmpty()) expectedMl += 25
                dayEntryVm.onSaveSlot(
                    timeMinutesOfDay = 30 + idx * 90,
                    feedingType = if (idx % 2 == 0) FeedingType.BREAST else FeedingType.MIXED,
                    amountMlRaw = ml,
                    note = "slot $idx",
                )
                assertNull(dayEntryVm.uiState.value.validationMessage)
            }

            assertEquals(12, dayEntryVm.uiState.value.feedingSlots.size)
            assertEquals(expectedMl, dayEntryVm.uiState.value.totalSupplementMl)

            val todaySummary = calendarVm.uiState.value.cells.first { it.date == today }.summary!!
            assertEquals(12, todaySummary.feedingCount)
            assertEquals(expectedMl, todaySummary.supplementMl)

            val todayFeedingsPoint = timeSeriesVm.uiState.value.points.first { it.date == today }
            assertEquals(12f, todayFeedingsPoint.value)

            calJob.cancel()
            tsJob.cancel()
        }
}
