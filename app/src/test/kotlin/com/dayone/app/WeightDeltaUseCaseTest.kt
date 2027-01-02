package com.dayone.app

import com.dayone.app.domain.formatter.WeightDeltaFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.usecase.ComputeWeightDeltaUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.dayentry.DayEntryViewModel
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
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class WeightDeltaUseCaseTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val useCase = ComputeWeightDeltaUseCase()
    private val resolveWeight = ResolveWeightCarryForwardUseCase()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `computes positive negative and zero delta for actual measurements`() {
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 12)

        val prior = WeightDisplay(grams = 3200f, isActual = true, measuredOnDate = d1)

        val gainRecord = DayRecord(date = d2, weightGrams = 3350f, isActualWeightMeasurement = true)
        val gainDelta = useCase.computeForActualDay(gainRecord, prior, birthActualWeight = null)
        assertNotNull(gainDelta)
        assertEquals(150, gainDelta!!.deltaFromPreviousGrams)
        assertNull(gainDelta.deltaFromBirthGrams)
        assertEquals("+150 g από 10/12", WeightDeltaFormatter.formatCompact(gainDelta))

        val lossRecord = DayRecord(date = d2, weightGrams = 3080f, isActualWeightMeasurement = true)
        val lossDelta = useCase.computeForActualDay(lossRecord, prior, birthActualWeight = null)
        assertNotNull(lossDelta)
        assertEquals(-120, lossDelta!!.deltaFromPreviousGrams)
        assertEquals("-120 g από 10/12", WeightDeltaFormatter.formatCompact(lossDelta))

        val flatRecord = DayRecord(date = d2, weightGrams = 3200f, isActualWeightMeasurement = true)
        val flatDelta = useCase.computeForActualDay(flatRecord, prior, birthActualWeight = null)
        assertNotNull(flatDelta)
        assertEquals(0, flatDelta!!.deltaFromPreviousGrams)
        assertEquals("0 g από 10/12", WeightDeltaFormatter.formatCompact(flatDelta))
    }

    @Test
    fun `returns null on carry-forward days null records and first measurement`() {
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 11)
        val prior = WeightDisplay(grams = 3200f, isActual = true, measuredOnDate = d1)

        // Carry-forward day (isActualWeightMeasurement = false, even if weightGrams non-null)
        val carryForwardRecord = DayRecord(date = d2, weightGrams = 3200f, isActualWeightMeasurement = false)
        assertNull(useCase.computeForActualDay(carryForwardRecord, prior, prior))

        // Day with no weight
        val emptyWeightRecord = DayRecord(date = d2, weightGrams = null, isActualWeightMeasurement = false)
        assertNull(useCase.computeForActualDay(emptyWeightRecord, prior, prior))

        // Null record
        assertNull(useCase.computeForActualDay(null, prior, prior))

        // First measurement ever (or on DayOne itself)
        val dayOneRecord = DayRecord(date = d1, weightGrams = 3200f, isActualWeightMeasurement = true)
        val dayOneBirth = WeightDisplay(grams = 3200f, isActual = true, measuredOnDate = d1)
        assertNull(useCase.computeForActualDay(dayOneRecord, priorActualWeight = null, birthActualWeight = dayOneBirth))
    }

    @Test
    fun `avoids duplicate label when previous actual equals birth weight and shows both when distinct`() {
        val birthDate = LocalDate.of(2026, 12, 1)
        val secondDate = LocalDate.of(2026, 12, 4)
        val thirdDate = LocalDate.of(2026, 12, 8)

        val birthWeight = WeightDisplay(grams = 3200f, isActual = true, measuredOnDate = birthDate)

        // Second measurement: previous actual IS birth weight -> single clean delta
        val secondRecord = DayRecord(date = secondDate, weightGrams = 3050f, isActualWeightMeasurement = true)
        val secondDelta = useCase.computeForActualDay(
            record = secondRecord,
            priorActualWeight = birthWeight,
            birthActualWeight = birthWeight,
        )
        assertNotNull(secondDelta)
        assertTrue(secondDelta!!.isPreviousSameAsBirth)
        assertEquals(-150, secondDelta.deltaFromPreviousGrams)
        assertEquals(-150, secondDelta.deltaFromBirthGrams)
        assertEquals("-150 g από γέννηση", WeightDeltaFormatter.formatCompact(secondDelta))

        // Third measurement: previous actual (04/12) differs from birth (01/12) -> both shown
        val secondActual = WeightDisplay(grams = 3050f, isActual = true, measuredOnDate = secondDate)
        val thirdRecord = DayRecord(date = thirdDate, weightGrams = 3380f, isActualWeightMeasurement = true)
        val thirdDelta = useCase.computeForActualDay(
            record = thirdRecord,
            priorActualWeight = secondActual,
            birthActualWeight = birthWeight,
        )
        assertNotNull(thirdDelta)
        assertFalse(thirdDelta!!.isPreviousSameAsBirth)
        assertEquals(330, thirdDelta.deltaFromPreviousGrams)
        assertEquals(180, thirdDelta.deltaFromBirthGrams)
        assertEquals("+330 g από 04/12 • +180 g από γέννηση", WeightDeltaFormatter.formatCompact(thirdDelta))
    }

    @Test
    fun `computeForLatestActualInPeriod ignores trailing carry-forward days and uses prior before period`() {
        val nov28 = LocalDate.of(2026, 11, 28)
        val dec02 = LocalDate.of(2026, 12, 2)
        val dec05 = LocalDate.of(2026, 12, 5)
        val dec06 = LocalDate.of(2026, 12, 6)

        val priorNov = WeightDisplay(grams = 3100f, isActual = true, measuredOnDate = nov28)
        val birthWeight = WeightDisplay(grams = 3200f, isActual = true, measuredOnDate = LocalDate.of(2026, 11, 20))

        // Carry-forward-only records in period -> null
        val carryOnly = listOf(
            DayRecord(date = dec05, urineCount = 4, weightGrams = null, isActualWeightMeasurement = false),
            DayRecord(date = dec06, urineCount = 5, weightGrams = 3100f, isActualWeightMeasurement = false),
        )
        assertNull(useCase.computeForLatestActualInPeriod(carryOnly, priorNov, birthWeight))

        // One actual inside period (dec02) + trailing carry-forward days -> compares dec02 against priorNov
        val oneActualPlusCarry = listOf(
            DayRecord(date = dec02, weightGrams = 3250f, isActualWeightMeasurement = true),
            DayRecord(date = dec05, urineCount = 5, weightGrams = null, isActualWeightMeasurement = false),
        )
        val oneDelta = useCase.computeForLatestActualInPeriod(oneActualPlusCarry, priorNov, birthWeight)
        assertNotNull(oneDelta)
        assertEquals(dec02, oneDelta!!.currentDate)
        assertEquals(150, oneDelta.deltaFromPreviousGrams)
        assertEquals(50, oneDelta.deltaFromBirthGrams)
    }

    @Test
    fun `DayEntryViewModel and buildCalendarUiState expose delta only for actual measurements`() =
        runTest(testDispatcher) {
            val birthDate = LocalDate.of(2026, 12, 1)
            val dec05 = LocalDate.of(2026, 12, 5)
            val dec06 = LocalDate.of(2026, 12, 6)

            val repo = FakeDayOneRepository()
            repo.saveBabyProfile(
                BabyProfile(
                    name = "Μαρία",
                    gender = BabyGender.GIRL,
                    birthDate = birthDate,
                    isOnboardingCompleted = true,
                ),
            )
            repo.importDayRecords(
                listOf(
                    DayRecord(date = birthDate, weightGrams = 3200f, isActualWeightMeasurement = true),
                    DayRecord(date = dec05, weightGrams = 3380f, isActualWeightMeasurement = true),
                    DayRecord(date = dec06, urineCount = 5, weightGrams = null, isActualWeightMeasurement = false),
                ),
                ImportStrategy.REPLACE_ALL,
            )

            // DayEntryViewModel on actual weighing day dec05
            val vm = DayEntryViewModel(
                initialDate = dec05,
                repository = repo,
                manageFeedingSlot = ManageFeedingSlotUseCase(repo),
                saveDayRecord = SaveDayRecordUseCase(repo),
                resolveWeightCarryForward = resolveWeight,
                computeWeightDelta = useCase,
            )
            assertTrue(vm.uiState.value.isActualWeightSavedToday)
            assertEquals("+180 g από γέννηση", vm.uiState.value.weightDeltaLabel)

            // Switch to carry-forward day dec06 -> effectiveWeight carried forward, but delta MUST be null
            vm.onSelectDate(dec06)
            assertFalse(vm.uiState.value.isActualWeightSavedToday)
            assertEquals(3380f, vm.uiState.value.effectiveWeight?.grams)
            assertNull(vm.uiState.value.weightDelta)
            assertNull(vm.uiState.value.weightDeltaLabel)

            // Calendar state for Dec 2026 -> latest actual is dec05, delta +180 g from birth
            val calendarState = buildCalendarUiState(
                month = YearMonth.of(2026, 12),
                today = dec06,
                records = repo.getAllDayRecords(),
                priorWeight = null,
                babyProfile = repo.getBabyProfile(),
                resolveWeightCarryForward = resolveWeight,
                birthActualWeight = WeightDisplay(3200f, isActual = true, measuredOnDate = birthDate),
                computeWeightDelta = useCase,
            )
            assertTrue(calendarState.latestDisplayWeight?.isActual == true)
            assertEquals("+180 g από γέννηση", calendarState.latestWeightDeltaLabel)
        }
}
