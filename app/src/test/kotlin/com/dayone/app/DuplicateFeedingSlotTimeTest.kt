package com.dayone.app

import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.SlotResult
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.DuplicateFeedingSlotTimeException
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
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
import java.time.LocalTime
import java.time.ZoneId

/**
 * Unit tests for exact-minute (`HH:mm`) duplicate feeding slot prevention across
 * [DayOneValidator], [ManageFeedingSlotUseCase], [FakeDayOneRepository], and [DayEntryViewModel].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DuplicateFeedingSlotTimeTest {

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
    fun `toCanonicalMinuteOfDay truncates seconds and nanoseconds to HH mm`() {
        assertEquals(9 * 60 + 30, DayOneValidator.toCanonicalMinuteOfDay(LocalTime.of(9, 30, 0, 0)))
        assertEquals(9 * 60 + 30, DayOneValidator.toCanonicalMinuteOfDay(LocalTime.of(9, 30, 59, 999_999_999)))
        assertEquals(0, DayOneValidator.toCanonicalMinuteOfDay(LocalTime.of(0, 0, 42)))
        assertEquals(1439, DayOneValidator.toCanonicalMinuteOfDay(LocalTime.of(23, 59, 59)))
    }

    @Test
    fun `hasDuplicateSlotTime and validateNoDuplicateSlotTime respect day, minute, and edit self-exclusion`() {
        val validator = DayOneValidator(fixedClock)
        val existing = listOf(
            FeedingSlot(id = 10L, dayDate = day, timeMinutesOfDay = 9 * 60 + 30, feedingType = FeedingType.BREAST),
            FeedingSlot(id = 20L, dayDate = day, timeMinutesOfDay = 11 * 60, feedingType = FeedingType.SUPPLEMENT, amountMl = 60),
        )

        // Same day & exact minute rejects new slot
        val newDuplicate = FeedingSlot(id = 0L, dayDate = day, timeMinutesOfDay = 9 * 60 + 30, feedingType = FeedingType.MIXED)
        assertTrue(DayOneValidator.hasDuplicateSlotTime(day, 9 * 60 + 30, existing))
        assertEquals(
            ValidationResult.Invalid(ValidationError.DUPLICATE_SLOT_TIME),
            validator.validateNoDuplicateSlotTime(newDuplicate, existing),
        )

        // Adjacent minute or different day allowed
        assertFalse(DayOneValidator.hasDuplicateSlotTime(day, 9 * 60 + 31, existing))
        assertFalse(DayOneValidator.hasDuplicateSlotTime(day.minusDays(1), 9 * 60 + 30, existing))

        // Out-of-bounds minute never produces a false duplicate match
        assertNull(DayOneValidator.normalizeTimeMinutesOfDay(-1))
        assertNull(DayOneValidator.normalizeTimeMinutesOfDay(1440))
        assertFalse(DayOneValidator.hasDuplicateSlotTime(day, -1, existing))

        // Self-exclusion allows editing slot 10 at 09:30, rejects moving slot 10 onto slot 20's 11:00
        assertEquals(
            ValidationResult.Valid,
            validator.validateNoDuplicateSlotTime(existing[0].copy(feedingType = FeedingType.MIXED, amountMl = 45), existing),
        )
        assertEquals(
            ValidationResult.Invalid(ValidationError.DUPLICATE_SLOT_TIME),
            validator.validateNoDuplicateSlotTime(existing[0].copy(timeMinutesOfDay = 11 * 60), existing),
        )
    }

    @Test
    fun `ManageFeedingSlotUseCase rejects duplicate add and move, allows self-edit, free minute, and undo`() = runTest {
        val repo = FakeDayOneRepository()
        val validator = DayOneValidator(fixedClock)
        val useCase = ManageFeedingSlotUseCase(repo, validator)

        assertEquals(
            SlotResult.Success,
            useCase.addSlot(
                FeedingSlot(dayDate = day, timeMinutesOfDay = 9 * 60 + 30, feedingType = FeedingType.BREAST, note = "πρώτο"),
            ),
        )
        assertEquals(
            SlotResult.Success,
            useCase.addSlot(
                FeedingSlot(dayDate = day, timeMinutesOfDay = 11 * 60, feedingType = FeedingType.SUPPLEMENT, amountMl = 60),
            ),
        )

        // Duplicate add rejected
        assertEquals(
            SlotResult.Error(ValidationError.DUPLICATE_SLOT_TIME),
            useCase.addSlot(
                FeedingSlot(dayDate = day, timeMinutesOfDay = 9 * 60 + 30, feedingType = FeedingType.SUPPLEMENT, amountMl = 90),
            ),
        )

        val slots = repo.observeDayRecord(day).first()!!.feedingSlots
        val firstSlot = slots.first { it.timeMinutesOfDay == 9 * 60 + 30 }

        // Edit without changing time succeeds (self-exclusion)
        assertEquals(
            SlotResult.Success,
            useCase.updateSlot(firstSlot.copy(feedingType = FeedingType.MIXED, amountMl = 45, note = "ενημερώθηκε")),
        )

        // Moving firstSlot onto secondSlot's exact minute rejected
        assertEquals(
            SlotResult.Error(ValidationError.DUPLICATE_SLOT_TIME),
            useCase.updateSlot(firstSlot.copy(timeMinutesOfDay = 11 * 60)),
        )

        // Moving firstSlot to free minute 09:31 succeeds
        assertEquals(
            SlotResult.Success,
            useCase.updateSlot(firstSlot.copy(timeMinutesOfDay = 9 * 60 + 31, feedingType = FeedingType.MIXED, amountMl = 45)),
        )

        // Delete + restore succeeds with no false collision
        val moved = repo.observeDayRecord(day).first()!!.feedingSlots.first { it.id == firstSlot.id }
        useCase.deleteSlot(moved.id)
        assertEquals(SlotResult.Success, useCase.restoreSlot(moved))
        assertEquals(2, repo.getSlotCountForDay(day))

        // Delete slot, insert a different slot at the same minute -> restoreSlot must reject duplicate
        val restored = repo.observeDayRecord(day).first()!!.feedingSlots.first { it.timeMinutesOfDay == 9 * 60 + 31 }
        useCase.deleteSlot(restored.id)
        assertEquals(
            SlotResult.Success,
            useCase.addSlot(
                FeedingSlot(dayDate = day, timeMinutesOfDay = 9 * 60 + 31, feedingType = FeedingType.BREAST),
            ),
        )
        assertEquals(
            SlotResult.Error(ValidationError.DUPLICATE_SLOT_TIME),
            useCase.restoreSlot(restored),
        )
        assertEquals(2, repo.getSlotCountForDay(day))
    }

    @Test
    fun `FakeDayOneRepository throws DuplicateFeedingSlotTimeException on direct duplicate writes and allows reuse after delete`() = runTest {
        val repo = FakeDayOneRepository()
        val id1 = repo.addFeedingSlot(FeedingSlot(dayDate = day, timeMinutesOfDay = 8 * 60, feedingType = FeedingType.BREAST))
        val id2 = repo.addFeedingSlot(FeedingSlot(dayDate = day, timeMinutesOfDay = 10 * 60, feedingType = FeedingType.BREAST))

        var addThrew = false
        try {
            repo.addFeedingSlot(FeedingSlot(dayDate = day, timeMinutesOfDay = 8 * 60, feedingType = FeedingType.SUPPLEMENT, amountMl = 30))
        } catch (e: DuplicateFeedingSlotTimeException) {
            addThrew = true
            assertEquals(day, e.dayDate)
            assertEquals(8 * 60, e.timeMinutesOfDay)
        }
        assertTrue(addThrew)

        var updateThrew = false
        try {
            repo.updateFeedingSlot(FeedingSlot(id = id2, dayDate = day, timeMinutesOfDay = 8 * 60, feedingType = FeedingType.BREAST))
        } catch (_: DuplicateFeedingSlotTimeException) {
            updateThrew = true
        }
        assertTrue(updateThrew)

        repo.deleteFeedingSlot(id1)
        val reAdded = repo.addFeedingSlot(FeedingSlot(dayDate = day, timeMinutesOfDay = 8 * 60, feedingType = FeedingType.MIXED, amountMl = 50))
        assertTrue(reAdded > 0L)
        assertEquals(2, repo.getSlotCountForDay(day))
    }

    @Test
    fun `DayEntryViewModel keeps dialog open on duplicate error, supports self-edit, free minute, undo, and independent diaper save`() = runTest {
        val repo = FakeDayOneRepository()
        val vm = DayEntryViewModel(
            initialDate = day,
            repository = repo,
            manageFeedingSlot = ManageFeedingSlotUseCase(repo, DayOneValidator(fixedClock)),
            saveDayRecord = SaveDayRecordUseCase(repo, DayOneValidator(fixedClock)),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
            computationDispatcher = testDispatcher,
            clock = fixedClock,
        )

        val existingId = repo.addFeedingSlot(
            FeedingSlot(dayDate = day, timeMinutesOfDay = 9 * 60 + 30, feedingType = FeedingType.BREAST),
        )
        assertEquals(1, vm.uiState.value.feedingSlots.size)

        // Attempt duplicate add at 09:30 -> dialog stays open with Greek duplicate message
        vm.onOpenAddSlotDialog()
        vm.onSaveSlot(
            timeMinutesOfDay = 9 * 60 + 30,
            feedingType = FeedingType.SUPPLEMENT,
            amountMlRaw = "90",
            note = "κρατήθηκε",
        )
        assertTrue(vm.uiState.value.isSlotDialogOpen)
        assertNotNull(vm.uiState.value.editingSlot)
        assertEquals(
            GreekFormatters.validationErrorMessage(ValidationError.DUPLICATE_SLOT_TIME),
            vm.uiState.value.slotDialogError,
        )
        assertEquals(1, vm.uiState.value.feedingSlots.size)

        // Change to free minute 09:31 -> closes dialog and persists
        vm.onSaveSlot(
            timeMinutesOfDay = 9 * 60 + 31,
            feedingType = FeedingType.SUPPLEMENT,
            amountMlRaw = "90",
            note = "κρατήθηκε",
        )
        assertFalse(vm.uiState.value.isSlotDialogOpen)
        assertNull(vm.uiState.value.slotDialogError)
        assertEquals(2, vm.uiState.value.feedingSlots.size)

        // Edit existing slot without changing time (09:30) -> succeeds (self-exclusion)
        val slotToEdit = vm.uiState.value.feedingSlots.first { it.id == existingId }
        vm.onOpenEditSlotDialog(slotToEdit)
        vm.onSaveSlot(
            timeMinutesOfDay = 9 * 60 + 30,
            feedingType = FeedingType.MIXED,
            amountMlRaw = "60",
            note = "αλλαγή τύπου",
        )
        assertFalse(vm.uiState.value.isSlotDialogOpen)
        val edited = vm.uiState.value.feedingSlots.first { it.id == existingId }
        assertEquals(FeedingType.MIXED, edited.feedingType)
        assertEquals(60, edited.amountMl)

        // Delete + Undo restores without false collision
        vm.onDeleteSlot(existingId)
        val undoEvent = vm.uiState.value.pendingUndoDeletedSlot
        assertNotNull(undoEvent)
        vm.onUndoDeleteSlot(undoEvent!!.slot)
        assertEquals(2, vm.uiState.value.feedingSlots.size)
        assertNull(vm.uiState.value.validationMessage)

        // Independent diaper save still succeeds with invalid weight draft present
        vm.onWeightGramsChange("99999")
        vm.onUrineCountChange(4)
        val persisted: DayRecord = repo.observeDayRecord(day).first()!!
        assertEquals(4, persisted.urineCount)
        assertEquals(2, persisted.feedingSlots.size)
        assertEquals("99999", vm.uiState.value.weightGramsText)
    }
}
