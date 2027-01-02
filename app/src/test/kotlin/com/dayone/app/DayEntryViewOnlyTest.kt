package com.dayone.app

import androidx.lifecycle.SavedStateHandle
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.util.GreekFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Unit tests verifying `view_only` state management, `SavedStateHandle` restoration, mutation
 * blocking across feeding slots/diapers/weight/height/save, navigation preservation, dialog
 * dismissal, and clean re-enabling (including duplicate `HH:mm` guard preservation).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DayEntryViewOnlyTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val zone = ZoneId.of("Europe/Athens")
    private val fixedClock = Clock.fixed(Instant.parse("2027-01-02T12:00:00Z"), zone)
    private val day = LocalDate.of(2027, 1, 2)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `view_only defaults to false, persists in SavedStateHandle, and restores cleanly`() = runTest {
        val repo = FakeDayOneRepository()
        val handle = SavedStateHandle()
        val vm = createViewModel(repo, handle)

        assertFalse(vm.uiState.value.isViewOnly)
        assertNull(handle.get<Boolean>(DayEntryViewModel.KEY_VIEW_ONLY))

        vm.onToggleViewOnly()
        assertTrue(vm.uiState.value.isViewOnly)
        assertEquals(true, handle.get<Boolean>(DayEntryViewModel.KEY_VIEW_ONLY))

        // Simulate recreation with the same SavedStateHandle
        val recreatedVm = createViewModel(repo, handle)
        assertTrue(recreatedVm.uiState.value.isViewOnly)

        recreatedVm.onToggleViewOnly()
        assertFalse(recreatedVm.uiState.value.isViewOnly)
        assertEquals(false, handle.get<Boolean>(DayEntryViewModel.KEY_VIEW_ONLY))
    }

    @Test
    fun `enabling view_only blocks all mutations, closes open slot dialog, and preserves navigation`() = runTest {
        val repo = FakeDayOneRepository()
        repo.saveDayRecord(
            DayRecord(
                date = day,
                urineCount = 2,
                stoolCount = 1,
                weightGrams = 3400f,
                isActualWeightMeasurement = true,
                heightMm = 520,
                isActualHeightMeasurement = true,
            ),
        )
        val slotId = repo.addFeedingSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = 9 * 60 + 30,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = 90,
                note = "πρωινό",
            ),
        )

        val vm = createViewModel(repo)
        vm.onOpenAddSlotDialog()
        assertTrue(vm.uiState.value.isSlotDialogOpen)

        // Enabling view_only closes any open slot dialog
        vm.onToggleViewOnly()
        assertTrue(vm.uiState.value.isViewOnly)
        assertFalse(vm.uiState.value.isSlotDialogOpen)
        assertNull(vm.uiState.value.editingSlot)

        // Attempt every mutation while view_only is active
        val existingSlot = vm.uiState.value.feedingSlots.single()
        vm.onOpenAddSlotDialog()
        assertFalse(vm.uiState.value.isSlotDialogOpen)
        vm.onOpenEditSlotDialog(existingSlot)
        assertFalse(vm.uiState.value.isSlotDialogOpen)
        vm.onSaveSlot(10 * 60, FeedingType.BREAST, "", "δεν πρέπει")
        vm.onDeleteSlot(slotId)
        vm.onUndoDeleteSlot(existingSlot.copy(timeMinutesOfDay = 11 * 60))
        vm.onUrineCountChange(5)
        vm.onStoolCountChange(4)
        vm.onWeightGramsChange("3900")
        vm.onClearTodayWeight()
        vm.onHeightCmChange("55")
        vm.onClearTodayHeight()
        vm.onSaveRecord()

        val persisted = repo.observeDayRecord(day).first()!!
        assertEquals(2, persisted.urineCount)
        assertEquals(1, persisted.stoolCount)
        assertEquals(3400f, persisted.weightGrams!!, 0.01f)
        assertEquals(520, persisted.heightMm)
        assertEquals(1, persisted.feedingSlots.size)
        assertEquals(slotId, persisted.feedingSlots.single().id)
        assertEquals("3400", vm.uiState.value.weightGramsText)
        assertEquals("52", vm.uiState.value.heightCmText)

        // Date navigation remains active and retains view_only
        vm.onSelectDate(day.minusDays(1))
        assertEquals(day.minusDays(1), vm.uiState.value.date)
        assertTrue(vm.uiState.value.isViewOnly)
    }

    @Test
    fun `disabling view_only restores normal editing and keeps duplicate HH mm guard active`() = runTest {
        val repo = FakeDayOneRepository()
        repo.addFeedingSlot(
            FeedingSlot(
                dayDate = day,
                timeMinutesOfDay = 9 * 60 + 30,
                feedingType = FeedingType.BREAST,
            ),
        )
        val vm = createViewModel(repo)

        vm.onSetViewOnly(true)
        vm.onUrineCountChange(3)
        assertEquals(0, vm.uiState.value.urineCount)

        vm.onSetViewOnly(false)
        vm.onUrineCountChange(3)
        assertEquals(3, repo.observeDayRecord(day).first()!!.urineCount)

        // Duplicate HH:mm guard remains intact after exiting view_only
        vm.onOpenAddSlotDialog()
        assertTrue(vm.uiState.value.isSlotDialogOpen)
        vm.onSaveSlot(9 * 60 + 30, FeedingType.SUPPLEMENT, "60", "")
        assertTrue(vm.uiState.value.isSlotDialogOpen)
        assertEquals(
            GreekFormatters.validationErrorMessage(ValidationError.DUPLICATE_SLOT_TIME),
            vm.uiState.value.slotDialogError,
        )

        // Free minute succeeds
        vm.onSaveSlot(9 * 60 + 31, FeedingType.SUPPLEMENT, "60", "")
        assertFalse(vm.uiState.value.isSlotDialogOpen)
        assertEquals(2, repo.getSlotCountForDay(day))
        assertNotNull(repo.observeDayRecord(day).first())
    }

    private fun createViewModel(
        repo: FakeDayOneRepository,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ): DayEntryViewModel = DayEntryViewModel(
        initialDate = day,
        repository = repo,
        manageFeedingSlot = ManageFeedingSlotUseCase(repo, DayOneValidator(fixedClock)),
        saveDayRecord = SaveDayRecordUseCase(repo, DayOneValidator(fixedClock)),
        resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        computationDispatcher = testDispatcher,
        clock = fixedClock,
        savedStateHandle = savedStateHandle,
    )
}
