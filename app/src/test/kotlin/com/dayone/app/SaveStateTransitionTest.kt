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
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.dayentry.hasFeedingSlotUnsavedChanges
import com.dayone.app.ui.profile.BabyProfileViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class SaveStateTransitionTest {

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
    fun `DayEntryViewModel transitions hasUnsavedChanges across edits, validation errors, saves and date switches`() =
        runTest {
            val d1 = LocalDate.of(2026, 12, 10)
            val d2 = LocalDate.of(2026, 12, 11)
            val repo = FakeDayOneRepository()
            repo.saveDayRecord(
                DayRecord(
                    date = d1,
                    urineCount = 3,
                    stoolCount = 1,
                    weightGrams = 3400f,
                    isActualWeightMeasurement = true,
                ),
            )

            val vm = DayEntryViewModel(
                initialDate = d1,
                repository = repo,
                manageFeedingSlot = ManageFeedingSlotUseCase(repo),
                saveDayRecord = SaveDayRecordUseCase(repo),
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
            )

            // Starts clean against persisted record
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            // Auto-saved feeding slots and diaper counts without pending weight edits stay saved
            vm.onOpenAddSlotDialog()
            vm.onSaveSlot(
                timeMinutesOfDay = 8 * 60,
                feedingType = FeedingType.BREAST,
                amountMlRaw = "",
                note = "",
            )
            assertTrue(vm.uiState.value.hasBreastMilk)
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            vm.onUrineCountChange(4)
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            // Editing weight marks unsaved; reverting clears it
            vm.onWeightGramsChange("3450")
            assertTrue(vm.uiState.value.hasUnsavedChanges)

            vm.onWeightGramsChange("3400")
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            // Invalid weight (e.g. 0) fails validation and keeps unsaved state
            vm.onWeightGramsChange("0")
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            vm.onSaveRecord()
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            assertNotNull(vm.uiState.value.validationMessage)

            // Valid save clears unsaved state
            vm.onWeightGramsChange("3460")
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            vm.onSaveRecord()
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            // Clearing saved weight text marks unsaved until saved or explicitly cleared
            vm.onWeightGramsChange("")
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            vm.onSaveRecord()
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            // Explicit clear action on saved weight ends clean
            vm.onWeightGramsChange("3480")
            vm.onSaveRecord()
            assertFalse(vm.uiState.value.hasUnsavedChanges)
            vm.onClearTodayWeight()
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            // Date switch resets pending draft state cleanly
            vm.onWeightGramsChange("3500")
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            vm.onSelectDate(d2)
            assertFalse(vm.uiState.value.hasUnsavedChanges)
        }

    @Test
    fun `DayEntryViewModel openSession preserves state on same sessionId and resets cleanly on new sessionId`() =
        runTest {
            val d1 = LocalDate.of(2026, 12, 10)
            val d2 = LocalDate.of(2026, 12, 11)
            val repo = FakeDayOneRepository()
            repo.saveDayRecord(
                DayRecord(
                    date = d1,
                    urineCount = 3,
                    stoolCount = 1,
                    weightGrams = 3400f,
                    isActualWeightMeasurement = true,
                ),
            )
            repo.saveDayRecord(
                DayRecord(
                    date = d2,
                    urineCount = 2,
                    stoolCount = 0,
                    weightGrams = 3450f,
                    isActualWeightMeasurement = true,
                ),
            )

            val vm = DayEntryViewModel(
                initialDate = d1,
                repository = repo,
                manageFeedingSlot = ManageFeedingSlotUseCase(repo),
                saveDayRecord = SaveDayRecordUseCase(repo),
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
            )

            vm.openSession(sessionId = 100L, date = d1)
            assertEquals(d1, vm.uiState.value.date)
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            vm.onWeightGramsChange("3410")
            assertTrue(vm.uiState.value.hasUnsavedChanges)

            // Same sessionId is a no-op and preserves unsaved draft + date
            vm.openSession(sessionId = 100L, date = d2)
            assertEquals(d1, vm.uiState.value.date)
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            assertEquals("3410", vm.uiState.value.weightGramsText)

            // New sessionId transitions cleanly to d2 with no unsaved state
            vm.openSession(sessionId = 200L, date = d2)
            assertEquals(d2, vm.uiState.value.date)
            assertFalse(vm.uiState.value.hasUnsavedChanges)
            assertEquals("3450", vm.uiState.value.weightGramsText)
            assertEquals(2, vm.uiState.value.urineCount)
            assertFalse(vm.uiState.value.hasBreastMilk)
        }

    @Test
    fun `BabyProfileViewModel tracks unsaved edits, immediate alert toggle, validation failure, and save`() =
        runTest {
            val repo = FakeDayOneRepository()
            repo.saveBabyProfile(
                BabyProfile(
                    name = "Μαρία",
                    gender = BabyGender.GIRL,
                    birthDate = LocalDate.of(2026, 12, 1),
                    isOnboardingCompleted = true,
                    photoPath = null,
                    recordAlertsEnabled = true,
                ),
            )
            val photoStore = InMemoryBabyPhotoStore()
            val vm = BabyProfileViewModel(
                isOnboarding = false,
                repository = repo,
                photoStore = photoStore,
            )

            // Loaded existing profile starts clean
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            // Immediate toggle when not onboarding persists directly and stays clean
            vm.onToggleRecordAlerts(false)
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            // Editing fields marks unsaved; reverting clears it
            vm.onNameChange("Ελένη")
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            vm.onNameChange("Μαρία")
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            vm.onGenderSelect(BabyGender.BOY)
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            vm.onGenderSelect(BabyGender.GIRL)
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            vm.onBirthDateSelect(LocalDate.of(2026, 12, 2))
            assertTrue(vm.uiState.value.hasUnsavedChanges)

            vm.onPhotoPicked("content://gallery/baby")
            assertTrue(vm.uiState.value.hasUnsavedChanges)

            var savedCalled = false
            vm.onSave { savedCalled = true }
            assertTrue(savedCalled)
            assertFalse(vm.uiState.value.hasUnsavedChanges)
        }

    @Test
    fun `BabyProfileViewModel onboarding starts unsaved, stays unsaved on validation error, and clears after save`() =
        runTest {
            val repo = FakeDayOneRepository()
            val vm = BabyProfileViewModel(
                isOnboarding = true,
                repository = repo,
                photoStore = InMemoryBabyPhotoStore(),
            )

            assertTrue(vm.uiState.value.hasUnsavedChanges)

            // Name without DOB triggers validation error and stays unsaved
            vm.onNameChange("Νίκος")
            vm.onGenderSelect(BabyGender.BOY)
            var savedCalled = false
            vm.onSave { savedCalled = true }
            assertFalse(savedCalled)
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            assertNotNull(vm.uiState.value.validationError)

            // Choosing DOB and saving transitions to saved state
            vm.onBirthDateSelect(LocalDate.of(2026, 12, 1))
            vm.onSave { savedCalled = true }
            assertTrue(savedCalled)
            assertFalse(vm.uiState.value.hasUnsavedChanges)
        }

    @Test
    fun `hasFeedingSlotUnsavedChanges detects new slots and edits vs reverts on existing slots`() {
        val newSlot = FeedingSlot(
            id = 0L,
            dayDate = LocalDate.of(2026, 12, 10),
            timeMinutesOfDay = 9 * 60 + 15,
            feedingType = FeedingType.BREAST,
            amountMl = null,
            note = "",
        )
        assertTrue(
            hasFeedingSlotUnsavedChanges(
                initialSlot = newSlot,
                hourText = "09",
                minuteText = "15",
                selectedType = FeedingType.BREAST,
                amountMlRaw = "",
                note = "",
            ),
        )

        val existingSlot = FeedingSlot(
            id = 42L,
            dayDate = LocalDate.of(2026, 12, 10),
            timeMinutesOfDay = 14 * 60 + 30,
            feedingType = FeedingType.MIXED,
            amountMl = 60,
            note = "Ήρεμο",
        )

        assertFalse(
            hasFeedingSlotUnsavedChanges(
                initialSlot = existingSlot,
                hourText = "14",
                minuteText = "30",
                selectedType = FeedingType.MIXED,
                amountMlRaw = "60",
                note = "Ήρεμο",
            ),
        )
        assertTrue(
            hasFeedingSlotUnsavedChanges(
                initialSlot = existingSlot,
                hourText = "14",
                minuteText = "35",
                selectedType = FeedingType.MIXED,
                amountMlRaw = "60",
                note = "Ήρεμο",
            ),
        )
        assertTrue(
            hasFeedingSlotUnsavedChanges(
                initialSlot = existingSlot,
                hourText = "14",
                minuteText = "30",
                selectedType = FeedingType.SUPPLEMENT,
                amountMlRaw = "60",
                note = "Ήρεμο",
            ),
        )
        assertTrue(
            hasFeedingSlotUnsavedChanges(
                initialSlot = existingSlot,
                hourText = "14",
                minuteText = "30",
                selectedType = FeedingType.MIXED,
                amountMlRaw = "",
                note = "Ήρεμο",
            ),
        )
        assertTrue(
            hasFeedingSlotUnsavedChanges(
                initialSlot = existingSlot,
                hourText = "14",
                minuteText = "30",
                selectedType = FeedingType.MIXED,
                amountMlRaw = "60",
                note = "Αλλαγή",
            ),
        )
    }

    @Test
    fun `DayEntryViewModel openSession on same date restores persisted weight and clears discarded draft`() =
        runTest {
            val d1 = LocalDate.of(2026, 12, 10)
            val repo = FakeDayOneRepository()
            repo.saveDayRecord(
                DayRecord(
                    date = d1,
                    urineCount = 3,
                    stoolCount = 1,
                    weightGrams = 3400f,
                    isActualWeightMeasurement = true,
                ),
            )

            val vm = DayEntryViewModel(
                initialDate = d1,
                repository = repo,
                manageFeedingSlot = ManageFeedingSlotUseCase(repo),
                saveDayRecord = SaveDayRecordUseCase(repo),
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
            )

            vm.openSession(sessionId = 100L, date = d1)
            assertEquals("3400", vm.uiState.value.weightGramsText)
            assertFalse(vm.uiState.value.hasUnsavedChanges)

            vm.onWeightGramsChange("3500")
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            assertEquals("3500", vm.uiState.value.weightGramsText)

            // Re-opening the same date with a new sessionId must discard the draft and restore 3400
            vm.openSession(sessionId = 200L, date = d1)
            assertEquals("3400", vm.uiState.value.weightGramsText)
            assertFalse(vm.uiState.value.hasUnsavedChanges)
            assertTrue(vm.uiState.value.isActualWeightSavedToday)

            // Subsequent edit comparisons must still reference persisted 3400 g
            vm.onWeightGramsChange("3450")
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            vm.onWeightGramsChange("3400")
            assertFalse(vm.uiState.value.hasUnsavedChanges)
        }

    @Test
    fun `DayEntryViewModel onSaveSlot ignores rapid duplicate clicks while save is in flight`() {
        val standardDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(standardDispatcher)
        try {
            runTest(standardDispatcher) {
                val d1 = LocalDate.of(2026, 12, 10)
                val repo = FakeDayOneRepository()
                val vm = DayEntryViewModel(
                    initialDate = d1,
                    repository = repo,
                    manageFeedingSlot = ManageFeedingSlotUseCase(repo),
                    saveDayRecord = SaveDayRecordUseCase(repo),
                    resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
                    computationDispatcher = standardDispatcher,
                )
                advanceUntilIdle()

                vm.onOpenAddSlotDialog()
                vm.onSaveSlot(
                    timeMinutesOfDay = 10 * 60,
                    feedingType = FeedingType.SUPPLEMENT,
                    amountMlRaw = "50",
                    note = "Διπλό πάτημα",
                )
                vm.onSaveSlot(
                    timeMinutesOfDay = 10 * 60,
                    feedingType = FeedingType.SUPPLEMENT,
                    amountMlRaw = "50",
                    note = "Διπλό πάτημα",
                )
                advanceUntilIdle()

                val saved = repo.observeDayRecord(d1).first()
                assertNotNull(saved)
                assertEquals(1, saved!!.feedingSlots.size)
            }
        } finally {
            Dispatchers.setMain(testDispatcher)
        }
    }
}

private class InMemoryBabyPhotoStore : BabyPhotoStore {
    private var counter = 1

    override suspend fun importPhoto(sourceUriString: String): Result<String> =
        Result.success("/data/files/baby_photos/test_${counter++}.jpg")

    override suspend fun deletePhoto(photoPath: String) = Unit

    override suspend fun cleanupUnusedPhotos(activePhotoPath: String?) = Unit

    override suspend fun deleteAllPhotos() = Unit
}
