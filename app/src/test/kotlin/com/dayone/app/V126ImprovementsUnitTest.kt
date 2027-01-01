package com.dayone.app

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.dayone.app.data.settings.DataStoreThemePreferenceStore
import com.dayone.app.domain.formatter.LastFeedingFormatter
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.ui.dayentry.DayEntryViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Unit tests covering v1.2.6 P0/P1 behaviors: decoupled diaper persistence, explicit save-error
 * reporting, delete + undo restoration, inline feeding-dialog validation retention, default
 * feeding type from latest entry, [LastFeedingFormatter], and cold-start theme persistence.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class V126ImprovementsUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val zone = ZoneId.of("Europe/Athens")
    private val fixedClock = Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), zone)
    private val today = LocalDate.of(2027, 1, 1)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `diaper save succeeds independently when weight and height drafts are invalid`() = runTest {
        val repo = FakeDayOneRepository()
        repo.saveDayRecord(
            DayRecord(
                date = today,
                urineCount = 1,
                stoolCount = 0,
                weightGrams = 3400f,
                isActualWeightMeasurement = true,
                heightMm = 520,
                isActualHeightMeasurement = true,
            ),
        )
        val vm = createViewModel(repo)

        // Enter invalid weight & height drafts that fail validation if coupled
        vm.onWeightGramsChange("99999")
        vm.onHeightCmChange("250")
        assertTrue(vm.uiState.value.hasUnsavedChanges)

        vm.onUrineCountChange(3)
        vm.onStoolCountChange(2)

        val persisted = repo.observeDayRecord(today).first()
        assertNotNull(persisted)
        assertEquals(3, persisted!!.urineCount)
        assertEquals(2, persisted.stoolCount)
        // Persisted weight & height remain untouched
        assertEquals(3400f, persisted.weightGrams!!, 0.01f)
        assertEquals(520, persisted.heightMm)
        // Invalid drafts remain in UI and marked unsaved
        assertEquals("99999", vm.uiState.value.weightGramsText)
        assertEquals("250", vm.uiState.value.heightCmText)
        assertTrue(vm.uiState.value.hasUnsavedChanges)
        assertNull(vm.uiState.value.validationMessage)
    }

    @Test
    fun `diaper save failure shows error and never displays unsaved count in UI`() = runTest {
        val failingRepo = object : FakeDayOneRepository() {
            var shouldFail = false
            override suspend fun saveDayRecord(record: DayRecord) {
                if (shouldFail) throw RuntimeException("disk full")
                super.saveDayRecord(record)
            }
        }
        failingRepo.saveDayRecord(DayRecord(date = today, urineCount = 1, stoolCount = 0))

        val vm = createViewModel(failingRepo)
        assertEquals(1, vm.uiState.value.urineCount)

        failingRepo.shouldFail = true
        vm.onUrineCountChange(2)

        assertEquals(1, vm.uiState.value.urineCount)
        assertEquals(DayEntryViewModel.DIAPER_SAVE_FAILED_MESSAGE, vm.uiState.value.validationMessage)
        assertEquals(1, failingRepo.observeDayRecord(today).first()!!.urineCount)
    }

    @Test
    fun `delete feeding slot emits undo event and undo restores identical slot data`() = runTest {
        val repo = FakeDayOneRepository()
        val vm = createViewModel(repo)

        val original = FeedingSlot(
            id = 0L,
            dayDate = today,
            timeMinutesOfDay = 9 * 60 + 30,
            feedingType = FeedingType.MIXED,
            amountMl = 90,
            note = "ήρεμο γεύμα",
            orderIndex = 0,
        )
        repo.addFeedingSlot(original)
        val inserted = vm.uiState.value.feedingSlots.single()

        vm.onDeleteSlot(inserted.id)
        assertTrue(vm.uiState.value.feedingSlots.isEmpty())
        val undoEvent = vm.uiState.value.pendingUndoDeletedSlot
        assertNotNull(undoEvent)
        assertEquals(inserted.timeMinutesOfDay, undoEvent!!.slot.timeMinutesOfDay)
        assertEquals(inserted.feedingType, undoEvent.slot.feedingType)
        assertEquals(90, undoEvent.slot.amountMl)
        assertEquals("ήρεμο γεύμα", undoEvent.slot.note)

        vm.onUndoDeleteSlot(undoEvent.slot)
        assertNull(vm.uiState.value.pendingUndoDeletedSlot)
        val restored = vm.uiState.value.feedingSlots.single()
        assertEquals(today, restored.dayDate)
        assertEquals(9 * 60 + 30, restored.timeMinutesOfDay)
        assertEquals(FeedingType.MIXED, restored.feedingType)
        assertEquals(90, restored.amountMl)
        assertEquals("ήρεμο γεύμα", restored.note)
        assertEquals(0, restored.orderIndex)
        assertEquals(90, vm.uiState.value.totalSupplementMl)
        assertTrue(vm.uiState.value.hasBreastMilk)
    }

    @Test
    fun `invalid slot save keeps dialog open with inline error`() = runTest {
        val repo = FakeDayOneRepository()
        val vm = createViewModel(repo)

        vm.onOpenAddSlotDialog()
        vm.onSaveSlot(
            timeMinutesOfDay = 10 * 60,
            feedingType = FeedingType.SUPPLEMENT,
            amountMlRaw = "600",
            note = "υπέρβαση",
        )

        assertTrue(vm.uiState.value.isSlotDialogOpen)
        assertNotNull(vm.uiState.value.editingSlot)
        assertNotNull(vm.uiState.value.slotDialogError)
        assertTrue(vm.uiState.value.feedingSlots.isEmpty())

        vm.onClearSlotDialogError()
        assertNull(vm.uiState.value.slotDialogError)
    }

    @Test
    fun `default feeding type uses latest recorded slot across days with breast fallback`() = runTest {
        val repo = FakeDayOneRepository()
        val vm = createViewModel(repo)

        // Fallback when no feeding exists yet
        vm.onOpenAddSlotDialog()
        assertEquals(FeedingType.BREAST, vm.uiState.value.editingSlot!!.feedingType)
        vm.onDismissSlotDialog()

        // Record a MIXED slot yesterday
        repo.addFeedingSlot(
            FeedingSlot(
                dayDate = today.minusDays(1),
                timeMinutesOfDay = 23 * 60,
                feedingType = FeedingType.MIXED,
                amountMl = 60,
            ),
        )
        vm.onOpenAddSlotDialog()
        assertEquals(FeedingType.MIXED, vm.uiState.value.editingSlot!!.feedingType)
        vm.onDismissSlotDialog()

        // Record a SUPPLEMENT slot today -> becomes the new default
        repo.addFeedingSlot(
            FeedingSlot(
                dayDate = today,
                timeMinutesOfDay = 8 * 60,
                feedingType = FeedingType.SUPPLEMENT,
                amountMl = 90,
            ),
        )
        vm.onOpenAddSlotDialog()
        assertEquals(FeedingType.SUPPLEMENT, vm.uiState.value.editingSlot!!.feedingType)
    }

    @Test
    fun `LastFeedingFormatter handles null, minutes, hours, and days cleanly`() {
        val now = LocalDateTime.of(2027, 1, 1, 14, 30)

        assertEquals(
            "Δεν έχει καταγραφεί τάισμα ακόμη",
            LastFeedingFormatter.formatRelativeToNow(null, now),
        )
        assertEquals(
            "Τελευταίο τάισμα πριν από <1 λεπτό",
            LastFeedingFormatter.formatRelativeToNow(slotAt(today, 14, 30), now),
        )
        assertEquals(
            "Τελευταίο τάισμα πριν από 1 λεπτό",
            LastFeedingFormatter.formatRelativeToNow(slotAt(today, 14, 29), now),
        )
        assertEquals(
            "Τελευταίο τάισμα πριν από 45 λεπτά",
            LastFeedingFormatter.formatRelativeToNow(slotAt(today, 13, 45), now),
        )
        assertEquals(
            "Τελευταίο τάισμα πριν από 1 ώρα",
            LastFeedingFormatter.formatRelativeToNow(slotAt(today, 13, 30), now),
        )
        assertEquals(
            "Τελευταίο τάισμα πριν από 2 ώρ. 15 λ.",
            LastFeedingFormatter.formatRelativeToNow(slotAt(today, 12, 15), now),
        )
        assertEquals(
            "Τελευταίο τάισμα πριν από 1 ημέρα",
            LastFeedingFormatter.formatRelativeToNow(slotAt(today.minusDays(1), 14, 30), now),
        )
        assertEquals(
            "Τελευταίο τάισμα πριν από 3 ημέρες",
            LastFeedingFormatter.formatRelativeToNow(slotAt(today.minusDays(3), 10, 0), now),
        )
    }

    @Test
    fun `DataStoreThemePreferenceStore persists light and dark override across cold-start instances`() = runTest {
        val file = tempFolder.newFile("ui_preferences.preferences_pb")
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds1 = PreferenceDataStoreFactory.create(
                scope = scope1,
                produceFile = { file },
            )
            val store1 = DataStoreThemePreferenceStore(ds1)
            assertNull(store1.getDarkThemeOverride())

            store1.setDarkThemeOverride(true)
            assertEquals(true, store1.getDarkThemeOverride())

            // Simulate cold start with a separate DataStore wrapper pointing to the same file
            scope1.cancel()
            val ds2 = PreferenceDataStoreFactory.create(
                scope = scope2,
                produceFile = { file },
            )
            val store2 = DataStoreThemePreferenceStore(ds2)
            assertEquals(true, store2.getDarkThemeOverride())

            store2.setDarkThemeOverride(false)
            assertEquals(false, store2.getDarkThemeOverride())

            store2.setDarkThemeOverride(null)
            assertNull(store2.getDarkThemeOverride())
        } finally {
            scope1.cancel()
            scope2.cancel()
        }
    }

    private fun slotAt(date: LocalDate, hour: Int, minute: Int) = FeedingSlot(
        dayDate = date,
        timeMinutesOfDay = hour * 60 + minute,
        feedingType = FeedingType.BREAST,
    )

    private fun createViewModel(repo: FakeDayOneRepository): DayEntryViewModel = DayEntryViewModel(
        initialDate = today,
        repository = repo,
        manageFeedingSlot = ManageFeedingSlotUseCase(repo),
        saveDayRecord = SaveDayRecordUseCase(repo),
        resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        computationDispatcher = testDispatcher,
        clock = fixedClock,
    )
}
