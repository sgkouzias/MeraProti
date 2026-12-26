package com.dayone.app

import com.dayone.app.data.local.entity.DayRecordEntity
import com.dayone.app.data.local.entity.DayRecordWithSlots
import com.dayone.app.data.local.entity.FeedingSlotEntity
import com.dayone.app.data.mapper.toDomain
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.hasBreastMilkInSlots
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.ui.calendar.CalendarViewModel
import com.dayone.app.ui.dayentry.DayEntryUiState
import com.dayone.app.ui.dayentry.DayEntryViewModel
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class DerivedBreastMilkTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val date = LocalDate.of(2026, 12, 18)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `hasBreastMilkInSlots and DayRecord derive true only for BREAST or MIXED slots`() {
        val emptySlots = emptyList<FeedingSlot>()
        assertFalse(hasBreastMilkInSlots(emptySlots))
        assertFalse(DayRecord(date = date, feedingSlots = emptySlots).hasBreastMilk)

        val supplementOnly = listOf(
            FeedingSlot(1L, date, 120, FeedingType.SUPPLEMENT, amountMl = 60),
            FeedingSlot(2L, date, 360, FeedingType.SUPPLEMENT, amountMl = 90),
        )
        assertFalse(hasBreastMilkInSlots(supplementOnly))
        assertFalse(DayRecord(date = date, feedingSlots = supplementOnly).hasBreastMilk)

        val breastOnly = listOf(
            FeedingSlot(1L, date, 120, FeedingType.BREAST),
        )
        assertTrue(hasBreastMilkInSlots(breastOnly))
        assertTrue(DayRecord(date = date, feedingSlots = breastOnly).hasBreastMilk)

        val breastWithSupplement = listOf(
            FeedingSlot(1L, date, 120, FeedingType.SUPPLEMENT, amountMl = 60),
            FeedingSlot(2L, date, 360, FeedingType.BREAST),
        )
        assertTrue(hasBreastMilkInSlots(breastWithSupplement))
        assertTrue(DayRecord(date = date, feedingSlots = breastWithSupplement).hasBreastMilk)

        val mixedOnly = listOf(
            FeedingSlot(1L, date, 120, FeedingType.MIXED, amountMl = 40),
        )
        assertTrue(hasBreastMilkInSlots(mixedOnly))
        assertTrue(DayRecord(date = date, feedingSlots = mixedOnly).hasBreastMilk)

        val mixedWithSupplement = listOf(
            FeedingSlot(1L, date, 120, FeedingType.SUPPLEMENT, amountMl = 60),
            FeedingSlot(2L, date, 360, FeedingType.MIXED, amountMl = 45),
        )
        assertTrue(hasBreastMilkInSlots(mixedWithSupplement))
        assertTrue(DayRecord(date = date, feedingSlots = mixedWithSupplement).hasBreastMilk)
    }

    @Test
    fun `DayRecordWithSlots toDomain ignores stale entity hasBreastMilk flag`() {
        val staleTrueWithEmptySlots = DayRecordWithSlots(
            dayRecord = DayRecordEntity(date = date.toString(), hasBreastMilk = true),
            slots = emptyList(),
        )
        assertFalse(staleTrueWithEmptySlots.toDomain().hasBreastMilk)

        val staleTrueWithSupplementOnly = DayRecordWithSlots(
            dayRecord = DayRecordEntity(date = date.toString(), hasBreastMilk = true),
            slots = listOf(
                FeedingSlotEntity(
                    id = 1L,
                    dayDate = date.toString(),
                    timeMinutesOfDay = 180,
                    feedingType = FeedingType.SUPPLEMENT.name,
                    amountMl = 60,
                ),
            ),
        )
        assertFalse(staleTrueWithSupplementOnly.toDomain().hasBreastMilk)

        val staleFalseWithBreastSlot = DayRecordWithSlots(
            dayRecord = DayRecordEntity(date = date.toString(), hasBreastMilk = false),
            slots = listOf(
                FeedingSlotEntity(
                    id = 2L,
                    dayDate = date.toString(),
                    timeMinutesOfDay = 240,
                    feedingType = FeedingType.BREAST.name,
                ),
            ),
        )
        assertTrue(staleFalseWithBreastSlot.toDomain().hasBreastMilk)

        val staleFalseWithMixedSlot = DayRecordWithSlots(
            dayRecord = DayRecordEntity(date = date.toString(), hasBreastMilk = false),
            slots = listOf(
                FeedingSlotEntity(
                    id = 3L,
                    dayDate = date.toString(),
                    timeMinutesOfDay = 300,
                    feedingType = FeedingType.MIXED.name,
                    amountMl = 30,
                ),
            ),
        )
        assertTrue(staleFalseWithMixedSlot.toDomain().hasBreastMilk)
    }

    @Test
    fun `DayEntryUiState derives hasBreastMilk and shareSummaryText uses 3-type breakdown without breast-milk suffix`() {
        val emptyState = DayEntryUiState(date = date, feedingSlots = emptyList())
        assertFalse(emptyState.hasBreastMilk)
        assertTrue(emptyState.shareSummaryText.lines().contains("• Θηλασμοί: 0"))
        assertFalse(emptyState.shareSummaryText.contains("(με μητρικό γάλα)"))

        val supplementState = DayEntryUiState(
            date = date,
            feedingSlots = listOf(FeedingSlot(1L, date, 120, FeedingType.SUPPLEMENT, amountMl = 60)),
        )
        assertFalse(supplementState.hasBreastMilk)
        assertTrue(supplementState.shareSummaryText.lines().contains("• Θηλασμοί: 1 (1 συμπλήρωμα)"))
        assertFalse(supplementState.shareSummaryText.contains("(με μητρικό γάλα)"))

        val breastState = DayEntryUiState(
            date = date,
            feedingSlots = listOf(FeedingSlot(1L, date, 120, FeedingType.BREAST)),
        )
        assertTrue(breastState.hasBreastMilk)
        assertTrue(breastState.shareSummaryText.lines().contains("• Θηλασμοί: 1 (1 μητρικό)"))
        assertFalse(breastState.shareSummaryText.contains("(με μητρικό γάλα)"))

        val mixedState = DayEntryUiState(
            date = date,
            feedingSlots = listOf(FeedingSlot(1L, date, 120, FeedingType.MIXED, amountMl = 45)),
        )
        assertTrue(mixedState.hasBreastMilk)
        assertTrue(mixedState.shareSummaryText.lines().contains("• Θηλασμοί: 1 (1 μικτός)"))
        assertFalse(mixedState.shareSummaryText.contains("(με μητρικό γάλα)"))
    }

    @Test
    fun `DayEntryViewModel and CalendarViewModel update derived hasBreastMilk without unsaved changes`() =
        runTest(testDispatcher) {
            val today = LocalDate.now()
            val endOfTodayClock = java.time.Clock.fixed(
                today.atTime(23, 59).atZone(java.time.ZoneId.systemDefault()).toInstant(),
                java.time.ZoneId.systemDefault(),
            )
            val validator = com.dayone.app.domain.validation.DayOneValidator(endOfTodayClock)
            val repo = FakeDayOneRepository()
            val resolveWeight = ResolveWeightCarryForwardUseCase()
            val dayEntryVm = DayEntryViewModel(
                initialDate = today,
                repository = repo,
                manageFeedingSlot = ManageFeedingSlotUseCase(repo, validator),
                saveDayRecord = SaveDayRecordUseCase(repo, validator),
                resolveWeightCarryForward = resolveWeight,
                clock = endOfTodayClock,
            )
            val calendarVm = CalendarViewModel(
                repository = repo,
                resolveWeightCarryForward = resolveWeight,
            )

            val calJob = backgroundScope.launch { calendarVm.uiState.collect() }

            fun calendarTodayHasBreastMilk(): Boolean =
                calendarVm.uiState.value.cells.first { it.date == today }.summary!!.hasBreastMilk

            assertFalse(dayEntryVm.uiState.value.hasBreastMilk)
            assertFalse(dayEntryVm.uiState.value.hasUnsavedChanges)
            assertFalse(calendarTodayHasBreastMilk())

            // 1. Add SUPPLEMENT slot -> stays false
            dayEntryVm.onOpenAddSlotDialog()
            dayEntryVm.onSaveSlot(
                timeMinutesOfDay = 8 * 60,
                feedingType = FeedingType.SUPPLEMENT,
                amountMlRaw = "60",
                note = "",
            )
            assertEquals(1, dayEntryVm.uiState.value.feedingSlots.size)
            assertFalse(dayEntryVm.uiState.value.hasBreastMilk)
            assertFalse(dayEntryVm.uiState.value.hasUnsavedChanges)
            assertFalse(calendarTodayHasBreastMilk())

            // 2. Add BREAST slot -> becomes true
            dayEntryVm.onOpenAddSlotDialog()
            dayEntryVm.onSaveSlot(
                timeMinutesOfDay = 10 * 60,
                feedingType = FeedingType.BREAST,
                amountMlRaw = "",
                note = "",
            )
            assertTrue(dayEntryVm.uiState.value.hasBreastMilk)
            assertFalse(dayEntryVm.uiState.value.hasUnsavedChanges)
            assertTrue(calendarTodayHasBreastMilk())

            // 3. Edit BREAST slot to MIXED -> stays true
            val breastSlot = dayEntryVm.uiState.value.feedingSlots.first { it.feedingType == FeedingType.BREAST }
            dayEntryVm.onOpenEditSlotDialog(breastSlot)
            dayEntryVm.onSaveSlot(
                timeMinutesOfDay = breastSlot.timeMinutesOfDay,
                feedingType = FeedingType.MIXED,
                amountMlRaw = "30",
                note = "",
            )
            assertTrue(dayEntryVm.uiState.value.hasBreastMilk)
            assertFalse(dayEntryVm.uiState.value.hasUnsavedChanges)
            assertTrue(calendarTodayHasBreastMilk())

            // 4. Edit MIXED slot to SUPPLEMENT -> becomes false
            val mixedSlot = dayEntryVm.uiState.value.feedingSlots.first { it.feedingType == FeedingType.MIXED }
            dayEntryVm.onOpenEditSlotDialog(mixedSlot)
            dayEntryVm.onSaveSlot(
                timeMinutesOfDay = mixedSlot.timeMinutesOfDay,
                feedingType = FeedingType.SUPPLEMENT,
                amountMlRaw = "50",
                note = "",
            )
            assertFalse(dayEntryVm.uiState.value.hasBreastMilk)
            assertFalse(dayEntryVm.uiState.value.hasUnsavedChanges)
            assertFalse(calendarTodayHasBreastMilk())

            // 5. Add MIXED slot -> becomes true, delete it -> becomes false
            dayEntryVm.onOpenAddSlotDialog()
            dayEntryVm.onSaveSlot(
                timeMinutesOfDay = 14 * 60,
                feedingType = FeedingType.MIXED,
                amountMlRaw = "40",
                note = "",
            )
            assertTrue(dayEntryVm.uiState.value.hasBreastMilk)
            assertFalse(dayEntryVm.uiState.value.hasUnsavedChanges)
            assertTrue(calendarTodayHasBreastMilk())

            val addedMixed = dayEntryVm.uiState.value.feedingSlots.first { it.feedingType == FeedingType.MIXED }
            dayEntryVm.onDeleteSlot(addedMixed.id)
            assertFalse(dayEntryVm.uiState.value.hasBreastMilk)
            assertFalse(dayEntryVm.uiState.value.hasUnsavedChanges)
            assertFalse(calendarTodayHasBreastMilk())

            calJob.cancel()
        }
}
