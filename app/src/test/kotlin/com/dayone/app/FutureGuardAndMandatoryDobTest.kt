package com.dayone.app

import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.SaveRecordResult
import com.dayone.app.domain.usecase.SlotResult
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import com.dayone.app.ui.calendar.CalendarViewModel
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.profile.BabyProfileViewModel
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class FutureGuardAndMandatoryDobTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val athensZone: ZoneId = ZoneId.of("Europe/Athens")
    // 2026-12-26 11:30:00 EET (UTC+2)
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-12-26T09:30:00Z"), athensZone)
    private val today: LocalDate = LocalDate.of(2026, 12, 26)
    private val nowMinutes = 11 * 60 + 30

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `validator rejects future date, future time today, null or future DOB, and accepts current minute`() {
        val validator = DayOneValidator(fixedClock)

        assertEquals(
            ValidationResult.Invalid(ValidationError.BIRTH_DATE_REQUIRED),
            validator.validateBirthDate(null),
        )
        assertEquals(
            ValidationResult.Invalid(ValidationError.FUTURE_BIRTH_DATE_NOT_ALLOWED),
            validator.validateBirthDate(today.plusDays(1)),
        )
        assertEquals(ValidationResult.Valid, validator.validateBirthDate(today))
        assertEquals(ValidationResult.Valid, validator.validateBirthDate(today.minusDays(10)))

        assertEquals(
            ValidationResult.Invalid(ValidationError.FUTURE_DATE_NOT_ALLOWED),
            validator.validateDayRecord(DayRecord(date = today.plusDays(1))),
        )
        assertEquals(
            ValidationResult.Invalid(ValidationError.FUTURE_TIME_NOT_ALLOWED),
            validator.validateSlotFields(
                FeedingSlot(dayDate = today, timeMinutesOfDay = nowMinutes + 1, feedingType = FeedingType.BREAST),
            ),
        )
        assertEquals(
            ValidationResult.Valid,
            validator.validateSlotFields(
                FeedingSlot(dayDate = today, timeMinutesOfDay = nowMinutes, feedingType = FeedingType.BREAST),
            ),
        )
        assertEquals(
            ValidationResult.Valid,
            validator.validateSlotFields(
                FeedingSlot(dayDate = today.minusDays(1), timeMinutesOfDay = 23 * 60 + 59, feedingType = FeedingType.BREAST),
            ),
        )
    }

    @Test
    fun `use cases block future day records and future feeding slot times`() = runTest {
        val repo = FakeDayOneRepository()
        val validator = DayOneValidator(fixedClock)
        val saveRecord = SaveDayRecordUseCase(repo, validator)
        val manageSlot = ManageFeedingSlotUseCase(repo, validator)

        assertEquals(
            SaveRecordResult.Error(ValidationError.FUTURE_DATE_NOT_ALLOWED),
            saveRecord(DayRecord(date = today.plusDays(1))),
        )
        assertEquals(
            SlotResult.Error(ValidationError.FUTURE_TIME_NOT_ALLOWED),
            manageSlot.addSlot(
                FeedingSlot(dayDate = today, timeMinutesOfDay = nowMinutes + 1, feedingType = FeedingType.BREAST),
            ),
        )
        assertEquals(
            SlotResult.Success,
            manageSlot.addSlot(
                FeedingSlot(dayDate = today, timeMinutesOfDay = nowMinutes, feedingType = FeedingType.BREAST),
            ),
        )
    }

    @Test
    fun `BabyProfileViewModel blocks save and skip without DOB and rejects future DOB`() = runTest {
        val repo = FakeDayOneRepository()
        val vm = BabyProfileViewModel(
            isOnboarding = true,
            repository = repo,
            photoStore = NoOpPhotoStore(),
            requiresBirthDateCompletion = true,
            clock = fixedClock,
        )

        var saved = false
        vm.onSave { saved = true }
        assertFalse(saved)
        assertNotNull(vm.uiState.value.validationError)

        var skipped = false
        vm.onSkipOnboarding { skipped = true }
        assertFalse(skipped)
        assertNotNull(vm.uiState.value.validationError)

        vm.onBirthDateSelect(today.plusDays(1))
        assertNull(vm.uiState.value.birthDate)
        assertNotNull(vm.uiState.value.validationError)

        vm.onBirthDateSelect(today.minusDays(5))
        vm.onNameChange("Ελένη")
        vm.onGenderSelect(BabyGender.GIRL)
        vm.onSave { saved = true }
        assertTrue(saved)
        assertEquals(today.minusDays(5), repo.getBabyProfile()?.birthDate)
    }

    @Test
    fun `DayEntryViewModel blocks selecting tomorrow and adding future time slot today`() = runTest {
        val repo = FakeDayOneRepository()
        val validator = DayOneValidator(fixedClock)
        val vm = DayEntryViewModel(
            initialDate = today,
            repository = repo,
            manageFeedingSlot = ManageFeedingSlotUseCase(repo, validator),
            saveDayRecord = SaveDayRecordUseCase(repo, validator),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
            clock = fixedClock,
        )

        vm.onSelectDate(today.plusDays(1))
        assertEquals(today, vm.uiState.value.date)
        assertNotNull(vm.uiState.value.validationMessage)

        vm.onOpenAddSlotDialog()
        vm.onSaveSlot(
            timeMinutesOfDay = nowMinutes + 5,
            feedingType = FeedingType.BREAST,
            amountMlRaw = "",
            note = "",
        )
        assertTrue(vm.uiState.value.feedingSlots.isEmpty())
        assertNotNull(vm.uiState.value.validationMessage)

        vm.onOpenAddSlotDialog()
        vm.onSaveSlot(
            timeMinutesOfDay = nowMinutes,
            feedingType = FeedingType.BREAST,
            amountMlRaw = "",
            note = "",
        )
        assertEquals(1, vm.uiState.value.feedingSlots.size)
    }

    @Test
    fun `CalendarViewModel ignores future dates in multi-day selection`() = runTest(testDispatcher) {
        val repo = FakeDayOneRepository()
        val vm = CalendarViewModel(
            repository = repo,
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
            todayProvider = { today },
        )
        val collectJob = backgroundScope.launch { vm.uiState.collect() }

        vm.onStartSelectionWithDate(today.plusDays(1))
        assertFalse(vm.uiState.value.isSelectionMode)
        assertTrue(vm.uiState.value.selectedDates.isEmpty())

        vm.onToggleDateSelection(today.plusDays(2))
        assertTrue(vm.uiState.value.selectedDates.isEmpty())

        vm.onSetDateSelected(today.plusDays(3), true)
        assertTrue(vm.uiState.value.selectedDates.isEmpty())

        vm.onStartSelectionWithDate(today)
        assertTrue(vm.uiState.value.isSelectionMode)
        assertEquals(setOf(today), vm.uiState.value.selectedDates)

        collectJob.cancel()
    }
}

private class NoOpPhotoStore : BabyPhotoStore {
    override suspend fun importPhoto(sourceUriString: String): Result<String> = Result.failure(UnsupportedOperationException())
    override suspend fun deletePhoto(photoPath: String) = Unit
    override suspend fun cleanupUnusedPhotos(activePhotoPath: String?) = Unit
    override suspend fun deleteAllPhotos() = Unit
}
