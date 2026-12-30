package com.dayone.app

import androidx.lifecycle.SavedStateHandle
import com.dayone.app.domain.formatter.StoolGapFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.usecase.ComputeStoolGapUseCase
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.util.GreekFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * Unit tests for calendar-day (`LocalDate`) stool gap calculation, Greek pluralization, and
 * non-blocking [DayEntryViewModel] warning banner behavior.
 *
 * Strictly verifies calendar-day math without any hourly or timestamp computation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StoolGapWarningTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val zone = ZoneId.of("Europe/Athens")
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-29T10:00:00Z"), zone)
    private val today = LocalDate.of(2026, 12, 29)
    private val birthDate = LocalDate.of(2026, 12, 10)
    private val useCase = ComputeStoolGapUseCase()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `stool today gives 0 days and no warning`() {
        val status = useCase.compute(
            targetDate = today,
            currentDayStoolCount = 1,
            latestPriorStoolDate = today.minusDays(5),
            birthDate = birthDate,
        )
        assertNotNull(status)
        assertEquals(0, status!!.daysSince)
        assertEquals(today, status.referenceDate)
        assertFalse(status.isUsingBirthDateFallback)
        assertFalse(status.shouldShowWarning)
        assertNull(StoolGapFormatter.formatWarningBanner(status))
        assertNull(StoolGapFormatter.formatDaysWithoutStool(0))
    }

    @Test
    fun `stool yesterday gives 1 day singular Greek label and no warning`() {
        val status = useCase.compute(
            targetDate = today,
            currentDayStoolCount = 0,
            latestPriorStoolDate = today.minusDays(1),
            birthDate = birthDate,
        )
        assertNotNull(status)
        assertEquals(1, status!!.daysSince)
        assertEquals(today.minusDays(1), status.referenceDate)
        assertFalse(status.isUsingBirthDateFallback)
        assertFalse(status.shouldShowWarning)
        assertNull(StoolGapFormatter.formatWarningBanner(status))
        assertEquals("Χωρίς καταγραφή κένωσης: 1 ημέρα", StoolGapFormatter.formatDaysWithoutStool(1))
        assertEquals("Χωρίς καταγραφή κένωσης: 1 ημέρα", GreekFormatters.formatStoolGapWarning(1))
    }

    @Test
    fun `stool 2 days ago triggers warning with plural Greek label`() {
        val status = useCase.compute(
            targetDate = today,
            currentDayStoolCount = 0,
            latestPriorStoolDate = today.minusDays(2),
            birthDate = birthDate,
        )
        assertNotNull(status)
        assertEquals(2, status!!.daysSince)
        assertTrue(status.shouldShowWarning)
        assertEquals("Χωρίς καταγραφή κένωσης: 2 ημέρες", StoolGapFormatter.formatWarningBanner(status))
    }

    @Test
    fun `stool 3 or more days ago triggers warning with exact day count`() {
        listOf(3, 5, 14).forEach { days ->
            val status = useCase.compute(
                targetDate = today,
                currentDayStoolCount = 0,
                latestPriorStoolDate = today.minusDays(days.toLong()),
                birthDate = birthDate,
            )
            assertNotNull(status)
            assertEquals(days, status!!.daysSince)
            assertTrue(status.shouldShowWarning)
            assertEquals("Χωρίς καταγραφή κένωσης: $days ημέρες", StoolGapFormatter.formatWarningBanner(status))
        }
    }

    @Test
    fun `no stool recorded falls back to dob and pre-birth or missing dob returns null`() {
        val onDob = useCase.compute(
            targetDate = birthDate,
            currentDayStoolCount = 0,
            latestPriorStoolDate = null,
            birthDate = birthDate,
        )
        assertNotNull(onDob)
        assertEquals(0, onDob!!.daysSince)
        assertTrue(onDob.isUsingBirthDateFallback)
        assertFalse(onDob.shouldShowWarning)

        val dobPlus1 = useCase.compute(
            targetDate = birthDate.plusDays(1),
            currentDayStoolCount = 0,
            latestPriorStoolDate = null,
            birthDate = birthDate,
        )
        assertNotNull(dobPlus1)
        assertEquals(1, dobPlus1!!.daysSince)
        assertTrue(dobPlus1.isUsingBirthDateFallback)
        assertFalse(dobPlus1.shouldShowWarning)

        val dobPlus2 = useCase.compute(
            targetDate = birthDate.plusDays(2),
            currentDayStoolCount = 0,
            latestPriorStoolDate = null,
            birthDate = birthDate,
        )
        assertNotNull(dobPlus2)
        assertEquals(2, dobPlus2!!.daysSince)
        assertEquals(birthDate, dobPlus2.referenceDate)
        assertTrue(dobPlus2.isUsingBirthDateFallback)
        assertTrue(dobPlus2.shouldShowWarning)
        assertEquals("Χωρίς καταγραφή κένωσης: 2 ημέρες", StoolGapFormatter.formatWarningBanner(dobPlus2))

        val dobPlus4 = useCase.compute(
            targetDate = birthDate.plusDays(4),
            currentDayStoolCount = 0,
            latestPriorStoolDate = null,
            birthDate = birthDate,
        )
        assertEquals("Χωρίς καταγραφή κένωσης: 4 ημέρες", StoolGapFormatter.formatWarningBanner(dobPlus4))

        assertNull(
            useCase.compute(
                targetDate = birthDate.minusDays(1),
                currentDayStoolCount = 0,
                latestPriorStoolDate = null,
                birthDate = birthDate,
            ),
        )
        assertNull(
            useCase.compute(
                targetDate = today,
                currentDayStoolCount = 0,
                latestPriorStoolDate = null,
                birthDate = null,
            ),
        )
    }

    @Test
    fun `backdated entries ignore stools strictly after targetDate`() {
        val records = listOf(
            DayRecord(date = birthDate.plusDays(2), stoolCount = 1),
            DayRecord(date = birthDate.plusDays(6), stoolCount = 0),
            DayRecord(date = birthDate.plusDays(8), stoolCount = 2),
        )

        // Evaluating birthDate + 6 must ignore birthDate + 8 and use birthDate + 2 -> 4 days
        val backdated = useCase.computeFromRecords(
            targetDate = birthDate.plusDays(6),
            records = records,
            birthDate = birthDate,
        )
        assertNotNull(backdated)
        assertEquals(birthDate.plusDays(2), backdated!!.referenceDate)
        assertEquals(4, backdated.daysSince)
        assertFalse(backdated.isUsingBirthDateFallback)
        assertEquals("Χωρίς καταγραφή κένωσης: 4 ημέρες", StoolGapFormatter.formatWarningBanner(backdated))

        // Evaluating birthDate + 2 (has stool = 1) -> 0 days
        val dayWithStool = useCase.computeFromRecords(
            targetDate = birthDate.plusDays(2),
            records = records,
            birthDate = birthDate,
        )
        assertEquals(0, dayWithStool!!.daysSince)
        assertNull(StoolGapFormatter.formatWarningBanner(dayWithStool))

        // Evaluating birthDate + 3 -> 1 day (no warning)
        val dayAfterStool = useCase.computeFromRecords(
            targetDate = birthDate.plusDays(3),
            records = records,
            birthDate = birthDate,
        )
        assertEquals(1, dayAfterStool!!.daysSince)
        assertFalse(dayAfterStool.shouldShowWarning)

        // Evaluating birthDate + 1 (before any recorded stool) -> falls back to dob
        val beforeFirstStool = useCase.computeFromRecords(
            targetDate = birthDate.plusDays(1),
            records = records,
            birthDate = birthDate,
        )
        assertEquals(birthDate, beforeFirstStool!!.referenceDate)
        assertEquals(1, beforeFirstStool.daysSince)
        assertTrue(beforeFirstStool.isUsingBirthDateFallback)
    }

    @Test
    fun `viewModel shows warning, clears on 0 to 1, restores on 1 to 0, and never blocks save`() = runTest {
        val repo = FakeDayOneRepository()
        repo.saveBabyProfile(
            BabyProfile(
                name = "Ελένη",
                gender = BabyGender.GIRL,
                birthDate = birthDate,
                isOnboardingCompleted = true,
            ),
        )
        repo.saveDayRecord(DayRecord(date = today.minusDays(3), stoolCount = 2))

        val vm = createViewModel(repo, today)
        assertEquals("Χωρίς καταγραφή κένωσης: 3 ημέρες", vm.uiState.value.stoolGapWarningMessage)

        // Saving with stoolCount == 0 must succeed (non-blocking)
        vm.onWeightGramsChange("3600")
        vm.onSaveRecord()
        assertNull(vm.uiState.value.validationMessage)
        assertNotNull(vm.uiState.value.saveFeedbackMessage)
        assertEquals("Χωρίς καταγραφή κένωσης: 3 ημέρες", vm.uiState.value.stoolGapWarningMessage)

        // Changing stoolCount from 0 -> 1 immediately hides warning
        vm.onStoolCountChange(1)
        assertEquals(1, vm.uiState.value.stoolCount)
        assertNull(vm.uiState.value.stoolGapWarningMessage)

        // Changing stoolCount from 1 -> 0 immediately restores warning
        vm.onStoolCountChange(0)
        assertEquals(0, vm.uiState.value.stoolCount)
        assertEquals("Χωρίς καταγραφή κένωσης: 3 ημέρες", vm.uiState.value.stoolGapWarningMessage)

        // Checkbox toggle works identically
        vm.onToggleStoolChecked(true)
        assertNull(vm.uiState.value.stoolGapWarningMessage)
        vm.onToggleStoolChecked(false)
        assertEquals("Χωρίς καταγραφή κένωσης: 3 ημέρες", vm.uiState.value.stoolGapWarningMessage)
    }

    @Test
    fun `viewModel handles backdated navigation and SavedStateHandle restoration`() = runTest {
        val repo = FakeDayOneRepository()
        repo.saveBabyProfile(
            BabyProfile(
                name = "Ελένη",
                gender = BabyGender.GIRL,
                birthDate = birthDate,
                isOnboardingCompleted = true,
            ),
        )
        repo.saveDayRecord(DayRecord(date = birthDate.plusDays(1), stoolCount = 1))
        repo.saveDayRecord(DayRecord(date = birthDate.plusDays(8), stoolCount = 1))

        val backdatedTarget = birthDate.plusDays(5) // 4 days after birthDate + 1, ignoring +8
        val vm = createViewModel(repo, today)
        vm.onSelectDate(backdatedTarget)
        assertEquals("Χωρίς καταγραφή κένωσης: 4 ημέρες", vm.uiState.value.stoolGapWarningMessage)

        // Restore into a new ViewModel with SavedStateHandle holding the backdated date
        val savedStateHandle = SavedStateHandle(mapOf(DayEntryViewModel.KEY_DATE to backdatedTarget.toString()))
        val restoredVm = createViewModel(repo, today, savedStateHandle)
        assertEquals(backdatedTarget, restoredVm.uiState.value.date)
        assertEquals("Χωρίς καταγραφή κένωσης: 4 ημέρες", restoredVm.uiState.value.stoolGapWarningMessage)
    }

    private fun createViewModel(
        repo: FakeDayOneRepository,
        initialDate: LocalDate,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ): DayEntryViewModel = DayEntryViewModel(
        initialDate = initialDate,
        repository = repo,
        manageFeedingSlot = ManageFeedingSlotUseCase(repo),
        saveDayRecord = SaveDayRecordUseCase(repo),
        resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        computationDispatcher = testDispatcher,
        clock = fixedClock,
        savedStateHandle = savedStateHandle,
    )
}
