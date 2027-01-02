package com.dayone.app

import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.usecase.DetectHistoricalRecordsUseCase
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.RecordExtremumType
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.ui.dayentry.DayEntryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class HistoricalRecordDetectionTest {

    private val detector = DetectHistoricalRecordsUseCase()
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
    fun `detects new max and new min across all 6 metrics when at least 2 prior samples exist`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)
        val d3 = LocalDate.of(2026, 12, 3)

        val history = listOf(
            DayRecord(
                date = d1,
                urineCount = 5,
                stoolCount = 2,
                weightGrams = 3200f,
                isActualWeightMeasurement = true,
                feedingSlots = listOf(
                    FeedingSlot(1L, d1, 60, FeedingType.MIXED, amountMl = 120),
                    FeedingSlot(2L, d1, 180, FeedingType.BREAST),
                    FeedingSlot(3L, d1, 300, FeedingType.BREAST),
                ),
            ),
            DayRecord(
                date = d2,
                urineCount = 7,
                stoolCount = 4,
                weightGrams = 3350f,
                isActualWeightMeasurement = true,
                feedingSlots = listOf(
                    FeedingSlot(4L, d2, 60, FeedingType.MIXED, amountMl = 150),
                    FeedingSlot(5L, d2, 180, FeedingType.BREAST),
                    FeedingSlot(6L, d2, 300, FeedingType.BREAST),
                    FeedingSlot(7L, d2, 420, FeedingType.BREAST),
                    FeedingSlot(8L, d2, 540, FeedingType.BREAST),
                ),
            ),
        )

        // d3 hits new max on weight (3480), feedings (6), urine (8), and new min on supplement (90), stool (1)
        val candidate = DayRecord(
            date = d3,
            urineCount = 8,
            stoolCount = 1,
            weightGrams = 3480f,
            isActualWeightMeasurement = true,
            feedingSlots = (1..6).map { idx ->
                FeedingSlot(
                    id = idx.toLong(),
                    dayDate = d3,
                    timeMinutesOfDay = idx * 60,
                    feedingType = if (idx == 1) FeedingType.SUPPLEMENT else FeedingType.BREAST,
                    amountMl = if (idx == 1) 90 else null,
                )
            },
        )

        val alerts = detector.detect(candidate, history)
        assertEquals(6, alerts.size)

        val byMetric = alerts.associateBy { it.metric }
        assertEquals(RecordExtremumType.NEW_MAX, byMetric[TimeSeriesMetric.FEEDINGS]?.type)
        assertEquals(RecordExtremumType.NEW_MAX, byMetric[TimeSeriesMetric.WEIGHT]?.type)
        assertEquals(RecordExtremumType.NEW_MIN, byMetric[TimeSeriesMetric.SUPPLEMENT_ML]?.type)
        assertEquals(RecordExtremumType.NEW_MIN, byMetric[TimeSeriesMetric.SUPPLEMENT_PER_FEEDING]?.type)
        assertEquals(RecordExtremumType.NEW_MIN, byMetric[TimeSeriesMetric.STOOL_COUNT]?.type)
        assertEquals(RecordExtremumType.NEW_MAX, byMetric[TimeSeriesMetric.URINE_COUNT]?.type)

        val consolidated = detector.formatConsolidatedMessage(alerts)
        assertTrue(consolidated.contains("Νέο ιστορικό μέγιστο: Βάρος 3.480 g"))
        assertTrue(consolidated.contains("Νέο ιστορικό ελάχιστο: Συμπλήρωμα 90 ml"))
        assertTrue(consolidated.contains("Νέο ιστορικό ελάχιστο: Συμπλήρωμα ανά θηλασμό 15 ml / θηλασμό"))
        assertTrue(consolidated.contains("Νέο ιστορικό μέγιστο: Θηλασμοί 6"))
        assertTrue(consolidated.contains("Νέο ιστορικό ελάχιστο: Κενώσεις 1"))
        assertTrue(consolidated.contains("Νέο ιστορικό μέγιστο: Ουρήσεις 8"))
    }

    @Test
    fun `ignores carried-forward weight both as candidate and as historical sample`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)
        val d3 = LocalDate.of(2026, 12, 3)

        // Only 1 actual weight measurement in history; d2 has non-actual weightGrams
        val historyWithOneActualAndOneCarried = listOf(
            DayRecord(date = d1, weightGrams = 3200f, isActualWeightMeasurement = true),
            DayRecord(date = d2, weightGrams = 3200f, isActualWeightMeasurement = false),
        )

        val candidateActual = DayRecord(date = d3, weightGrams = 3400f, isActualWeightMeasurement = true)
        // Must NOT trigger because there is only 1 actual historical weight (needs >= 2)
        assertTrue(detector.detect(candidateActual, historyWithOneActualAndOneCarried).isEmpty())

        // Even with 2 actual historical weights, a non-actual candidate must be ignored
        val historyWithTwoActual = listOf(
            DayRecord(date = d1, weightGrams = 3200f, isActualWeightMeasurement = true),
            DayRecord(date = d2, weightGrams = 3300f, isActualWeightMeasurement = true),
        )
        val candidateCarried = DayRecord(date = d3, weightGrams = 3500f, isActualWeightMeasurement = false)
        assertTrue(detector.detect(candidateCarried, historyWithTwoActual).isEmpty())
    }

    @Test
    fun `ignores metrics with fewer than 2 prior samples zero values and boundary ties`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)
        val d3 = LocalDate.of(2026, 12, 3)

        // Only 1 prior day -> never triggers
        val onePrior = listOf(
            DayRecord(date = d1, urineCount = 5, stoolCount = 2, weightGrams = 3200f, isActualWeightMeasurement = true),
        )
        val candidateAfterOne = DayRecord(date = d2, urineCount = 9, stoolCount = 1, weightGrams = 3500f, isActualWeightMeasurement = true)
        assertTrue(detector.detect(candidateAfterOne, onePrior).isEmpty())

        // 2 prior days, but candidate has 0 counts/ml and ties on weight
        val twoPrior = listOf(
            DayRecord(
                date = d1,
                urineCount = 5,
                stoolCount = 2,
                weightGrams = 3200f,
                isActualWeightMeasurement = true,
                feedingSlots = listOf(FeedingSlot(1L, d1, 60, FeedingType.SUPPLEMENT, amountMl = 60)),
            ),
            DayRecord(
                date = d2,
                urineCount = 7,
                stoolCount = 4,
                weightGrams = 3400f,
                isActualWeightMeasurement = true,
                feedingSlots = listOf(FeedingSlot(2L, d2, 60, FeedingType.SUPPLEMENT, amountMl = 80)),
            ),
        )

        val zeroAndTieCandidate = DayRecord(
            date = d3,
            urineCount = 0,
            stoolCount = 0,
            weightGrams = 3400f, // exact tie with max
            isActualWeightMeasurement = true,
            feedingSlots = emptyList(), // 0 feedings and 0 ml
        )
        assertTrue(detector.detect(zeroAndTieCandidate, twoPrior).isEmpty())
    }

    @Test
    fun `re-saving the same day without changing metric value does not produce false repeat alerts`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)
        val d3 = LocalDate.of(2026, 12, 3)

        val d3Initial = DayRecord(
            date = d3,
            urineCount = 9,
            stoolCount = 3,
            weightGrams = 3500f,
            isActualWeightMeasurement = true,
        )
        val allHistory = listOf(
            DayRecord(date = d1, urineCount = 5, stoolCount = 2, weightGrams = 3200f, isActualWeightMeasurement = true),
            DayRecord(date = d2, urineCount = 7, stoolCount = 4, weightGrams = 3350f, isActualWeightMeasurement = true),
            d3Initial,
        )

        // Initial save (no previous record for d3) -> alerts urine (9) and weight (3500)
        val firstAlerts = detector.detect(d3Initial, allHistory, previousRecordForDate = null)
        assertEquals(setOf(TimeSeriesMetric.URINE_COUNT, TimeSeriesMetric.WEIGHT), firstAlerts.map { it.metric }.toSet())

        // Re-save same day with unchanged values -> 0 alerts
        val repeatAlerts = detector.detect(d3Initial, allHistory, previousRecordForDate = d3Initial)
        assertTrue(repeatAlerts.isEmpty())

        // Edit d3 weight higher while keeping urine unchanged -> alerts only WEIGHT
        val d3Updated = d3Initial.copy(weightGrams = 3550f)
        val updatedAlerts = detector.detect(d3Updated, allHistory, previousRecordForDate = d3Initial)
        assertEquals(1, updatedAlerts.size)
        assertEquals(TimeSeriesMetric.WEIGHT, updatedAlerts.single().metric)
        assertEquals(RecordExtremumType.NEW_MAX, updatedAlerts.single().type)
    }

    @Test
    fun `DayEntryViewModel emits alert once on record save suppresses repeat and respects profile toggle`() = runTest {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)
        val d3 = LocalDate.of(2026, 12, 3)

        val repo = FakeDayOneRepository()
        repo.importDayRecords(
            listOf(
                DayRecord(date = d1, urineCount = 5, weightGrams = 3200f, isActualWeightMeasurement = true),
                DayRecord(date = d2, urineCount = 7, weightGrams = 3300f, isActualWeightMeasurement = true),
            ),
            ImportStrategy.REPLACE_ALL,
        )

        val vm = DayEntryViewModel(
            initialDate = d3,
            repository = repo,
            manageFeedingSlot = ManageFeedingSlotUseCase(repo),
            saveDayRecord = SaveDayRecordUseCase(repo),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
            detectHistoricalRecords = detector,
        )

        vm.onWeightGramsChange("3480")
        vm.onSaveRecord()

        assertEquals(1, vm.uiState.value.recordAlertLines.size)
        assertTrue(vm.uiState.value.recordAlertLines.single().contains("3.480 g"))

        // Dismiss and re-save same day -> must NOT re-emit
        vm.onDismissRecordAlerts()
        assertTrue(vm.uiState.value.recordAlertLines.isEmpty())
        vm.onSaveRecord()
        assertTrue(vm.uiState.value.recordAlertLines.isEmpty())

        // Disable alerts in profile and set a new record -> must NOT emit
        repo.saveBabyProfile(
            BabyProfile(
                name = "Νίκος",
                gender = BabyGender.BOY,
                recordAlertsEnabled = false,
                isOnboardingCompleted = true,
            ),
        )
        vm.onWeightGramsChange("3600")
        vm.onSaveRecord()
        assertTrue(vm.uiState.value.recordAlertLines.isEmpty())
    }
}
