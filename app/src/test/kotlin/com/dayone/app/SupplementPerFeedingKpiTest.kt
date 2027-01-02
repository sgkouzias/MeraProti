package com.dayone.app

import com.dayone.app.data.local.entity.DayRecordEntity
import com.dayone.app.data.local.entity.DayRecordWithSlots
import com.dayone.app.data.local.entity.FeedingSlotEntity
import com.dayone.app.data.mapper.toDomain
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.ResolvedDaySummary
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.domain.model.computeSupplementPerFeedingMl
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.spreadsheet.SpreadsheetSchema
import com.dayone.app.domain.spreadsheet.ImportStrategy
import com.dayone.app.domain.spreadsheet.SpreadsheetParseResult
import com.dayone.app.domain.storage.BabyPhotoStore
import com.dayone.app.domain.usecase.BuildTimeSeriesUseCase
import com.dayone.app.domain.usecase.DetectHistoricalRecordsUseCase
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.RecordExtremumType
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.SpreadsheetHistoryUseCase
import com.dayone.app.ui.dayentry.DayEntryUiState
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.profile.BabyProfileViewModel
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class SupplementPerFeedingKpiTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val codec = SpreadsheetExportFormatter(ResolveWeightCarryForwardUseCase())
    private val detector = DetectHistoricalRecordsUseCase()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // --- 1. Day Summary KPI calculation & conditional visibility ---

    @Test
    fun `hides KPI in day summary when feedings are zero or ratio is zero and displays when positive`() {
        val date = LocalDate.of(2026, 12, 10)

        // 0 feedings, 0 ml -> hidden
        val noFeedings = DayEntryUiState(date = date, feedingSlots = emptyList())
        assertNull(noFeedings.supplementPerFeedingMl)
        assertNull(noFeedings.supplementPerFeedingLabel)
        assertFalse(noFeedings.shouldShowSupplementPerFeedingKpi)

        // >0 feedings, 0 ml -> hidden
        val zeroSupplement = DayEntryUiState(
            date = date,
            feedingSlots = listOf(
                FeedingSlot(1L, date, 120, FeedingType.BREAST, amountMl = null),
                FeedingSlot(2L, date, 360, FeedingType.BREAST, amountMl = 0),
            ),
        )
        assertEquals(2, zeroSupplement.feedingCount)
        assertEquals(0, zeroSupplement.totalSupplementMl)
        assertNull(zeroSupplement.supplementPerFeedingMl)
        assertNull(zeroSupplement.supplementPerFeedingLabel)
        assertFalse(zeroSupplement.shouldShowSupplementPerFeedingKpi)

        // >0 feedings, >0 ml (integer ratio: 60 / 3 = 20)
        val integerRatio = DayEntryUiState(
            date = date,
            feedingSlots = listOf(
                FeedingSlot(1L, date, 120, FeedingType.BREAST),
                FeedingSlot(2L, date, 360, FeedingType.MIXED, amountMl = 25),
                FeedingSlot(3L, date, 600, FeedingType.SUPPLEMENT, amountMl = 35),
            ),
        )
        assertTrue(integerRatio.shouldShowSupplementPerFeedingKpi)
        assertEquals(20f, integerRatio.supplementPerFeedingMl!!, 0.001f)
        assertEquals("20 ml / θηλασμό", integerRatio.supplementPerFeedingLabel)

        // >0 feedings, >0 ml (decimal ratio: 75 / 2 = 37.5 -> 37,5)
        val halfRatio = DayEntryUiState(
            date = date,
            feedingSlots = listOf(
                FeedingSlot(1L, date, 120, FeedingType.MIXED, amountMl = 45),
                FeedingSlot(2L, date, 360, FeedingType.MIXED, amountMl = 30),
            ),
        )
        assertTrue(halfRatio.shouldShowSupplementPerFeedingKpi)
        assertEquals(37.5f, halfRatio.supplementPerFeedingMl!!, 0.001f)
        assertEquals("37,5 ml / θηλασμό", halfRatio.supplementPerFeedingLabel)

        // >0 feedings, >0 ml (repeating decimal: 80 / 3 = 26.666 -> 26,7)
        val repeatingRatio = ResolvedDaySummary(
            date = date,
            feedingCount = 3,
            hasBreastMilk = true,
            supplementMl = 80,
            urineCount = 5,
            stoolCount = 2,
            weightDisplay = null,
            hasAnyLoggedData = true,
        )
        assertEquals(80f / 3f, repeatingRatio.supplementPerFeedingMl!!, 0.001f)
        assertNull(computeSupplementPerFeedingMl(totalSupplementMl = 40, feedingCount = 0))
    }

    @Test
    fun `formats inline summary phrase only when positive`() {
        val date = LocalDate.of(2026, 12, 10)

        val noFeedings = DayEntryUiState(date = date, feedingSlots = emptyList())
        assertNull(noFeedings.supplementPerFeedingInlineSummary)

        val zeroSupplement = DayEntryUiState(
            date = date,
            feedingSlots = listOf(FeedingSlot(1L, date, 120, FeedingType.BREAST, amountMl = 0)),
        )
        assertNull(zeroSupplement.supplementPerFeedingInlineSummary)

        val integerRatio = DayEntryUiState(
            date = date,
            feedingSlots = listOf(
                FeedingSlot(1L, date, 120, FeedingType.BREAST),
                FeedingSlot(2L, date, 360, FeedingType.MIXED, amountMl = 25),
                FeedingSlot(3L, date, 600, FeedingType.SUPPLEMENT, amountMl = 35),
            ),
        )
        assertEquals("20 ml συμπληρώματος ανά θηλασμό", integerRatio.supplementPerFeedingInlineSummary)

        val decimalRatio = DayEntryUiState(
            date = date,
            feedingSlots = List(5) { index ->
                FeedingSlot(
                    id = index + 1L,
                    dayDate = date,
                    timeMinutesOfDay = index * 180,
                    feedingType = FeedingType.MIXED,
                    amountMl = if (index == 0) 168 else 0,
                )
            },
        )
        assertEquals("33,6 ml συμπληρώματος ανά θηλασμό", decimalRatio.supplementPerFeedingInlineSummary)
    }

    @Test
    fun `DayEntryViewModel dynamically shows and hides KPI as slots are added edited and deleted`() =
        runTest(testDispatcher) {
            val today = LocalDate.of(2026, 12, 15)
            val repo = FakeDayOneRepository()
            val vm = DayEntryViewModel(
                initialDate = today,
                repository = repo,
                manageFeedingSlot = ManageFeedingSlotUseCase(repo),
                saveDayRecord = SaveDayRecordUseCase(repo),
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
                detectHistoricalRecords = detector,
            )

            // Initially 0 slots -> hidden
            assertFalse(vm.uiState.value.shouldShowSupplementPerFeedingKpi)

            // Add breast-only slot -> 1 feeding, 0 ml -> still hidden
            vm.onOpenAddSlotDialog()
            vm.onSaveSlot(120, FeedingType.BREAST, "", "")
            assertFalse(vm.uiState.value.shouldShowSupplementPerFeedingKpi)

            // Add supplement slot 60 ml -> 2 feedings, 60 ml -> 30 ml / θηλασμό -> visible
            vm.onOpenAddSlotDialog()
            vm.onSaveSlot(300, FeedingType.SUPPLEMENT, "60", "")
            assertTrue(vm.uiState.value.shouldShowSupplementPerFeedingKpi)
            assertEquals(30f, vm.uiState.value.supplementPerFeedingMl!!, 0.001f)
            assertEquals("30 ml / θηλασμό", vm.uiState.value.supplementPerFeedingLabel)

            // Delete supplement slot -> back to 1 breast slot (0 ml) -> hidden again
            val suppSlot = vm.uiState.value.feedingSlots.last()
            vm.onDeleteSlot(suppSlot.id)
            assertFalse(vm.uiState.value.shouldShowSupplementPerFeedingKpi)
            assertNull(vm.uiState.value.supplementPerFeedingLabel)
        }

    @Test
    fun `DayRecordWithSlots toDomain ignores stale entity KPI and computes from slots`() {
        val date = LocalDate.of(2026, 12, 13)
        val relation = DayRecordWithSlots(
            dayRecord = DayRecordEntity(
                date = date.toString(),
                supplementMl = 999,
                supplementPerFeedingMl = 500f,
            ),
            slots = listOf(
                FeedingSlotEntity(1L, date.toString(), 120, FeedingType.SUPPLEMENT.name, amountMl = 45),
                FeedingSlotEntity(2L, date.toString(), 360, FeedingType.BREAST.name, amountMl = null),
                FeedingSlotEntity(3L, date.toString(), 600, FeedingType.MIXED.name, amountMl = 30),
            ),
        )

        val domain = relation.toDomain()
        assertEquals(75, domain.supplementMl)
        assertEquals(25f, domain.supplementPerFeedingMl!!, 0.001f)
    }

    // --- 2. Chart («Γράφημα») KPI series & summary stats ---

    @Test
    fun `TimeSeriesViewModel computes KPI series and stats excluding zero and empty days`() =
        runTest(testDispatcher) {
            val d1 = LocalDate.of(2026, 12, 1)
            val d2 = LocalDate.of(2026, 12, 2)
            val d3 = LocalDate.of(2026, 12, 3)
            val d4 = LocalDate.of(2026, 12, 4)

            val repo = FakeDayOneRepository()
            repo.importDayRecords(
                listOf(
                    // d1: 2 feedings, 60 ml -> 30f
                    DayRecord(
                        date = d1,
                        feedingSlots = listOf(
                            FeedingSlot(1L, d1, 120, FeedingType.MIXED, amountMl = 60),
                            FeedingSlot(2L, d1, 360, FeedingType.BREAST),
                        ),
                    ),
                    // d2: 3 feedings, 0 ml -> null
                    DayRecord(
                        date = d2,
                        feedingSlots = listOf(
                            FeedingSlot(3L, d2, 100, FeedingType.BREAST),
                            FeedingSlot(4L, d2, 260, FeedingType.BREAST),
                            FeedingSlot(5L, d2, 420, FeedingType.BREAST),
                        ),
                    ),
                    // d3: missing (0 feedings) -> null
                    // d4: 2 feedings, 90 ml -> 45f
                    DayRecord(
                        date = d4,
                        feedingSlots = listOf(
                            FeedingSlot(6L, d4, 150, FeedingType.SUPPLEMENT, amountMl = 45),
                            FeedingSlot(7L, d4, 450, FeedingType.SUPPLEMENT, amountMl = 45),
                        ),
                    ),
                ),
                ImportStrategy.REPLACE_ALL,
            )

            val vm = TimeSeriesViewModel(
                initialReferenceMonth = YearMonth.of(2026, 12),
                repository = repo,
                buildTimeSeries = BuildTimeSeriesUseCase(),
            )
            val job = backgroundScope.launch { vm.uiState.collect() }

            vm.onSelectMetric(TimeSeriesMetric.SUPPLEMENT_PER_FEEDING)
            vm.onSelectRange(TimeSeriesRange.SELECTED_MONTH)

            val pointsByDate = vm.uiState.value.points.associateBy { it.date }
            assertEquals(30f, pointsByDate[d1]?.value!!, 0.001f)
            assertNull(pointsByDate[d2]?.value)
            assertNull(pointsByDate[d3]?.value)
            assertEquals(45f, pointsByDate[d4]?.value!!, 0.001f)

            val stats = vm.uiState.value.summaryStats
            assertEquals(30f, stats.minValue!!, 0.001f)
            assertEquals(45f, stats.maxValue!!, 0.001f)
            assertEquals(37.5f, stats.averageValue!!, 0.001f)
            assertEquals(2, stats.actualMeasurementsCount)

            // Month with no data -> null stats, no NaN
            vm.onShiftReferenceMonth(-1)
            val emptyStats = vm.uiState.value.summaryStats
            assertNull(emptyStats.minValue)
            assertNull(emptyStats.maxValue)
            assertNull(emptyStats.averageValue)
            assertEquals(0, emptyStats.actualMeasurementsCount)

            job.cancel()
        }

    // --- 3. Historical max/min alerts for KPI & permanent toggle ---

    @Test
    fun `detects historical max and min for KPI while ignoring zero days and ties`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)
        val d3 = LocalDate.of(2026, 12, 3)
        val d4 = LocalDate.of(2026, 12, 4)

        val history = listOf(
            // d1: 120 / 4 = 30
            DayRecord(
                date = d1,
                feedingSlots = listOf(
                    FeedingSlot(1L, d1, 60, FeedingType.SUPPLEMENT, amountMl = 120),
                    FeedingSlot(2L, d1, 180, FeedingType.BREAST),
                    FeedingSlot(3L, d1, 300, FeedingType.BREAST),
                    FeedingSlot(4L, d1, 420, FeedingType.BREAST),
                ),
            ),
            // d2: 0 ml (must NOT count toward baseline or min)
            DayRecord(
                date = d2,
                feedingSlots = listOf(FeedingSlot(5L, d2, 120, FeedingType.BREAST)),
            ),
            // d3: 100 / 2 = 50
            DayRecord(
                date = d3,
                feedingSlots = listOf(
                    FeedingSlot(6L, d3, 60, FeedingType.MIXED, amountMl = 50),
                    FeedingSlot(7L, d3, 240, FeedingType.MIXED, amountMl = 50),
                ),
            ),
        )

        // New max: 120 / 2 = 60 (> 50)
        val newMaxCandidate = DayRecord(
            date = d4,
            feedingSlots = listOf(
                FeedingSlot(8L, d4, 60, FeedingType.SUPPLEMENT, amountMl = 60),
                FeedingSlot(9L, d4, 240, FeedingType.SUPPLEMENT, amountMl = 60),
            ),
        )
        val maxAlerts = detector.detect(newMaxCandidate, history)
        val maxKpi = maxAlerts.single { it.metric == TimeSeriesMetric.SUPPLEMENT_PER_FEEDING }
        assertEquals(RecordExtremumType.NEW_MAX, maxKpi.type)
        assertEquals(60f, maxKpi.newValue, 0.001f)
        assertEquals(50f, maxKpi.previousRecordValue, 0.001f)
        assertEquals("Νέο ιστορικό μέγιστο: Συμπλήρωμα ανά θηλασμό 60 ml / θηλασμό", detector.formatAlertLine(maxKpi))

        // New min: 45 / 2 = 22.5 (< 30)
        val newMinCandidate = DayRecord(
            date = d4,
            feedingSlots = listOf(
                FeedingSlot(10L, d4, 60, FeedingType.MIXED, amountMl = 45),
                FeedingSlot(11L, d4, 240, FeedingType.BREAST),
            ),
        )
        val minAlerts = detector.detect(newMinCandidate, history)
        val minKpi = minAlerts.single { it.metric == TimeSeriesMetric.SUPPLEMENT_PER_FEEDING }
        assertEquals(RecordExtremumType.NEW_MIN, minKpi.type)
        assertEquals(22.5f, minKpi.newValue, 0.001f)
        assertEquals("Νέο ιστορικό ελάχιστο: Συμπλήρωμα ανά θηλασμό 22,5 ml / θηλασμό", detector.formatAlertLine(minKpi))

        // Zero ml day must NOT trigger NEW_MIN alert
        val zeroMlCandidate = DayRecord(
            date = d4,
            feedingSlots = listOf(FeedingSlot(12L, d4, 120, FeedingType.BREAST)),
        )
        assertTrue(detector.detect(zeroMlCandidate, history).none { it.metric == TimeSeriesMetric.SUPPLEMENT_PER_FEEDING })

        // Tie with historical max (50) must NOT trigger
        val tieCandidate = DayRecord(
            date = d4,
            feedingSlots = listOf(FeedingSlot(13L, d4, 120, FeedingType.SUPPLEMENT, amountMl = 50)),
        )
        assertTrue(detector.detect(tieCandidate, history).none { it.metric == TimeSeriesMetric.SUPPLEMENT_PER_FEEDING })
    }

    @Test
    fun `DayEntryViewModel emits KPI record alert and respects immediately persisted BabyProfile toggle`() =
        runTest(testDispatcher) {
            val d1 = LocalDate.of(2026, 12, 1)
            val d2 = LocalDate.of(2026, 12, 2)
            val d3 = LocalDate.of(2026, 12, 3)

            val repo = FakeDayOneRepository()
            repo.saveBabyProfile(
                BabyProfile(
                    name = "Μαρία",
                    gender = BabyGender.GIRL,
                    isOnboardingCompleted = true,
                    recordAlertsEnabled = true,
                ),
            )
            repo.importDayRecords(
                listOf(
                    // d1: 1 feeding, 30 ml -> KPI 30
                    DayRecord(d1, feedingSlots = listOf(FeedingSlot(1L, d1, 120, FeedingType.SUPPLEMENT, amountMl = 30))),
                    // d2: 1 feeding, 40 ml -> KPI 40
                    DayRecord(d2, feedingSlots = listOf(FeedingSlot(2L, d2, 120, FeedingType.SUPPLEMENT, amountMl = 40))),
                ),
                ImportStrategy.REPLACE_ALL,
            )

            val profileVm = BabyProfileViewModel(
                isOnboarding = false,
                repository = repo,
                photoStore = NoOpBabyPhotoStore(),
            )
            val dayVm = DayEntryViewModel(
                initialDate = d3,
                repository = repo,
                manageFeedingSlot = ManageFeedingSlotUseCase(repo),
                saveDayRecord = SaveDayRecordUseCase(repo),
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
                detectHistoricalRecords = detector,
            )

            // d3: 2 feedings (0 ml + 100 ml) -> KPI 50 (new max over 40)
            dayVm.onOpenAddSlotDialog()
            dayVm.onSaveSlot(60, FeedingType.BREAST, "", "")
            dayVm.onOpenAddSlotDialog()
            dayVm.onSaveSlot(180, FeedingType.SUPPLEMENT, "100", "")

            assertTrue(
                dayVm.uiState.value.recordAlertLines.any {
                    it.contains("Νέο ιστορικό μέγιστο: Συμπλήρωμα ανά θηλασμό 50 ml / θηλασμό")
                },
            )
            dayVm.onDismissRecordAlerts()

            // Toggle OFF via BabyProfileViewModel (persisted immediately without needing Save button)
            profileVm.onToggleRecordAlerts(false)
            assertFalse(repo.getBabyProfile()!!.recordAlertsEnabled)

            // Increase d3 KPI to 70 (140 / 2, new max) -> must NOT emit alert while disabled
            val suppSlot = dayVm.uiState.value.feedingSlots.last()
            dayVm.onOpenEditSlotDialog(suppSlot)
            dayVm.onSaveSlot(180, FeedingType.SUPPLEMENT, "140", "")
            assertTrue(dayVm.uiState.value.recordAlertLines.isEmpty())

            // Toggle ON again -> immediately persisted and re-enabled
            profileVm.onToggleRecordAlerts(true)
            assertTrue(repo.getBabyProfile()!!.recordAlertsEnabled)

            dayVm.onOpenEditSlotDialog(dayVm.uiState.value.feedingSlots.last())
            dayVm.onSaveSlot(180, FeedingType.SUPPLEMENT, "160", "")
            assertTrue(
                dayVm.uiState.value.recordAlertLines.any {
                    it.contains("Νέο ιστορικό μέγιστο: Συμπλήρωμα ανά θηλασμό 80 ml / θηλασμό")
                },
            )
        }

    // --- 4. Excel (.xlsx / .csv) import WITH and WITHOUT KPI data + auto-recalculation ---

    @Test
    fun `xlsx export includes KPI column and round-trips accurately`() = runTest {
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 11)
        val records = listOf(
            DayRecord(
                date = d1,
                feedingSlots = listOf(
                    FeedingSlot(1L, d1, 120, FeedingType.BREAST),
                    FeedingSlot(2L, d1, 360, FeedingType.MIXED, amountMl = 45),
                ),
            ),
            DayRecord(
                date = d2,
                feedingSlots = listOf(FeedingSlot(3L, d2, 180, FeedingType.BREAST)),
            ),
        )

        val xlsxBytes = codec.exportToXlsx(records)
        val entries = readZipEntries(xlsxBytes)
        val sheet1 = entries["xl/worksheets/sheet1.xml"] ?: ""
        assertTrue(sheet1.contains(SpreadsheetSchema.KPI_SUPPLEMENT_PER_FEEDING_HEADER))
        assertTrue(sheet1.contains("22.5"))

        val parsed = codec.parse(xlsxBytes)
        assertTrue(parsed is SpreadsheetParseResult.Success)
        val parsedRecords = (parsed as SpreadsheetParseResult.Success).data.records
        assertEquals(22.5f, parsedRecords[0].supplementPerFeedingMl!!, 0.001f)
        assertNull(parsedRecords[1].supplementPerFeedingMl)
    }

    @Test
    fun `imports xlsx WITHOUT KPI column and auto-calculates KPI across repository and chart`() =
        runTest(testDispatcher) {
            val sharedStringsXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="12" uniqueCount="12">
                  <si><t>Ημερομηνία</t></si>
                  <si><t>Μητρικός_Θηλασμός</t></si>
                  <si><t>Πλήθος_Θηλασμών</t></si>
                  <si><t>Σύνολο_Συμπληρώματος_ml</t></si>
                  <si><t>Ούρηση</t></si>
                  <si><t>Κένωση</t></si>
                  <si><t>Βάρος_g</t></si>
                  <si><t>Πραγματική_Ζύγιση</t></si>
                  <si><t>Αύξων_Αριθμός</t></si>
                  <si><t>Ώρα_Έναρξης</t></si>
                  <si><t>Συμπλήρωμα_ml</t></si>
                  <si><t>Σημείωση</t></si>
                </sst>
            """.trimIndent()

            // Legacy 8-column Daily Summary (NO KPI column)
            val sheet1Xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>1</v></c>
                      <c r="C1" t="s"><v>2</v></c>
                      <c r="D1" t="s"><v>3</v></c>
                      <c r="E1" t="s"><v>4</v></c>
                      <c r="F1" t="s"><v>5</v></c>
                      <c r="G1" t="s"><v>6</v></c>
                      <c r="H1" t="s"><v>7</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="inlineStr"><is><t>2026-12-10</t></is></c>
                      <c r="B2" t="inlineStr"><is><t>Ναι</t></is></c>
                      <c r="C2"><v>3</v></c>
                      <c r="D2"><v>80</v></c>
                      <c r="E2"><v>5</v></c>
                      <c r="F2"><v>2</v></c>
                      <c r="G2"><v>3300</v></c>
                      <c r="H2" t="inlineStr"><is><t>Ναι</t></is></c>
                    </row>
                    <row r="3">
                      <c r="A3" t="inlineStr"><is><t>2026-12-11</t></is></c>
                      <c r="B3" t="inlineStr"><is><t>Όχι</t></is></c>
                      <c r="C3"><v>0</v></c>
                      <c r="D3"><v>0</v></c>
                      <c r="E3"><v>4</v></c>
                      <c r="F3"><v>1</v></c>
                    </row>
                  </sheetData>
                </worksheet>
            """.trimIndent()

            // Feeding slots for 2026-12-10: 3 feedings totaling 80 ml -> KPI = 80/3 = 26.67
            val sheet2Xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>8</v></c>
                      <c r="C1" t="s"><v>9</v></c>
                      <c r="D1" t="s"><v>10</v></c>
                      <c r="E1" t="s"><v>11</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="inlineStr"><is><t>2026-12-10</t></is></c>
                      <c r="B2"><v>1</v></c>
                      <c r="C2" t="inlineStr"><is><t>08:00</t></is></c>
                      <c r="D2"><v>35</v></c>
                      <c r="E2" t="inlineStr"><is><t>Μικτό</t></is></c>
                    </row>
                    <row r="3">
                      <c r="A3" t="inlineStr"><is><t>2026-12-10</t></is></c>
                      <c r="B3"><v>2</v></c>
                      <c r="C3" t="inlineStr"><is><t>12:00</t></is></c>
                      <c r="D3"><v>0</v></c>
                      <c r="E3" t="inlineStr"><is><t>Μητρικός</t></is></c>
                    </row>
                    <row r="4">
                      <c r="A4" t="inlineStr"><is><t>2026-12-10</t></is></c>
                      <c r="B4"><v>3</v></c>
                      <c r="C4" t="inlineStr"><is><t>16:00</t></is></c>
                      <c r="D4"><v>45</v></c>
                      <c r="E4" t="inlineStr"><is><t>Συμπλήρωμα</t></is></c>
                    </row>
                  </sheetData>
                </worksheet>
            """.trimIndent()

            val xlsxBytes = buildCustomXlsx(sharedStringsXml, sheet1Xml, sheet2Xml)
            val repo = FakeDayOneRepository()
            val sync = SpreadsheetHistoryUseCase(repo, codec)

            val parsedResult = sync.parseImport(xlsxBytes)
            assertTrue(parsedResult is SpreadsheetParseResult.Success)
            val parsed = (parsedResult as SpreadsheetParseResult.Success).data
            sync.applyImport(parsed.records, ImportStrategy.REPLACE_ALL)

            val stored = repo.getAllDayRecords()
            assertEquals(2, stored.size)
            assertEquals(80f / 3f, stored[0].supplementPerFeedingMl!!, 0.001f)
            assertNull(stored[1].supplementPerFeedingMl)

            // Verify chart ViewModel reflects imported & auto-calculated KPI immediately
            val tsVm = TimeSeriesViewModel(
                initialReferenceMonth = YearMonth.of(2026, 12),
                repository = repo,
                buildTimeSeries = BuildTimeSeriesUseCase(),
            )
            val tsJob = backgroundScope.launch { tsVm.uiState.collect() }
            tsVm.onSelectMetric(TimeSeriesMetric.SUPPLEMENT_PER_FEEDING)
            tsVm.onSelectRange(TimeSeriesRange.SELECTED_MONTH)

            val pointsByDate = tsVm.uiState.value.points.associateBy { it.date }
            assertEquals(80f / 3f, pointsByDate[LocalDate.of(2026, 12, 10)]?.value!!, 0.001f)
            assertNull(pointsByDate[LocalDate.of(2026, 12, 11)]?.value)
            tsJob.cancel()
        }

    @Test
    fun `imports xlsx WITH stale or mid-table KPI column and recalculates KPI from feeding slots`() =
        runTest {
            val sharedStringsXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="13" uniqueCount="13">
                  <si><t>Ημερομηνία</t></si>
                  <si><t>Μητρικός_Θηλασμός</t></si>
                  <si><t>Πλήθος_Θηλασμών</t></si>
                  <si><t>Σύνολο_Συμπληρώματος_ml</t></si>
                  <si><t>Συμπλήρωμα_ανά_Θηλασμό_ml</t></si>
                  <si><t>Ούρηση</t></si>
                  <si><t>Κένωση</t></si>
                  <si><t>Βάρος_g</t></si>
                  <si><t>Πραγματική_Ζύγιση</t></si>
                  <si><t>Αύξων_Αριθμός</t></si>
                  <si><t>Ώρα_Έναρξης</t></si>
                  <si><t>Συμπλήρωμα_ml</t></si>
                  <si><t>Σημείωση</t></si>
                </sst>
            """.trimIndent()

            // KPI column placed in column E (mid-table) with stale value 999 on row 2 and blank on row 3
            val sheet1Xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>1</v></c>
                      <c r="C1" t="s"><v>2</v></c>
                      <c r="D1" t="s"><v>3</v></c>
                      <c r="E1" t="s"><v>4</v></c>
                      <c r="F1" t="s"><v>5</v></c>
                      <c r="G1" t="s"><v>6</v></c>
                      <c r="H1" t="s"><v>7</v></c>
                      <c r="I1" t="s"><v>8</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="inlineStr"><is><t>2026-12-14</t></is></c>
                      <c r="B2" t="inlineStr"><is><t>Ναι</t></is></c>
                      <c r="C2"><v>2</v></c>
                      <c r="D2"><v>999</v></c>
                      <c r="E2"><v>999</v></c>
                      <c r="F2"><v>6</v></c>
                      <c r="G2"><v>3</v></c>
                      <c r="H2"><v>3450</v></c>
                      <c r="I2" t="inlineStr"><is><t>Ναι</t></is></c>
                    </row>
                    <row r="3">
                      <c r="A3" t="inlineStr"><is><t>2026-12-15</t></is></c>
                      <c r="B3" t="inlineStr"><is><t>Όχι</t></is></c>
                      <c r="C3"><v>1</v></c>
                      <c r="D3"><v>50</v></c>
                      <c r="F3"><v>5</v></c>
                      <c r="G3"><v>2</v></c>
                    </row>
                  </sheetData>
                </worksheet>
            """.trimIndent()

            // Slots: 2026-12-14 has 2 slots (30 + 45 = 75 ml -> KPI 37.5); 2026-12-15 has 1 slot (50 ml -> KPI 50)
            val sheet2Xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>9</v></c>
                      <c r="C1" t="s"><v>10</v></c>
                      <c r="D1" t="s"><v>11</v></c>
                      <c r="E1" t="s"><v>12</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="inlineStr"><is><t>2026-12-14</t></is></c>
                      <c r="B2"><v>1</v></c>
                      <c r="C2" t="inlineStr"><is><t>09:00</t></is></c>
                      <c r="D2"><v>30</v></c>
                      <c r="E2" t="inlineStr"><is><t>Μικτό</t></is></c>
                    </row>
                    <row r="3">
                      <c r="A3" t="inlineStr"><is><t>2026-12-14</t></is></c>
                      <c r="B3"><v>2</v></c>
                      <c r="C3" t="inlineStr"><is><t>14:00</t></is></c>
                      <c r="D3"><v>45</v></c>
                      <c r="E3" t="inlineStr"><is><t>Συμπλήρωμα</t></is></c>
                    </row>
                    <row r="4">
                      <c r="A4" t="inlineStr"><is><t>2026-12-15</t></is></c>
                      <c r="B4"><v>1</v></c>
                      <c r="C4" t="inlineStr"><is><t>10:30</t></is></c>
                      <c r="D4"><v>50</v></c>
                      <c r="E4" t="inlineStr"><is><t>Συμπλήρωμα</t></is></c>
                    </row>
                  </sheetData>
                </worksheet>
            """.trimIndent()

            val xlsxBytes = buildCustomXlsx(sharedStringsXml, sheet1Xml, sheet2Xml)
            val result = codec.parse(xlsxBytes)
            assertTrue(result is SpreadsheetParseResult.Success)
            val records = (result as SpreadsheetParseResult.Success).data.records
            assertEquals(2, records.size)
            assertEquals(75, records[0].supplementMl)
            assertEquals(37.5f, records[0].supplementPerFeedingMl!!, 0.001f)
            assertEquals(6, records[0].urineCount)
            assertEquals(3, records[0].stoolCount)
            assertEquals(3450f, records[0].weightGrams)
            assertEquals(50, records[1].supplementMl)
            assertEquals(50f, records[1].supplementPerFeedingMl!!, 0.001f)
        }

    @Test
    fun `imports legacy csv without KPI column and auto-calculates KPI`() {
        val legacyCsv = """
            [${SpreadsheetSchema.SHEET_DAILY_SUMMARY}]
            ${SpreadsheetSchema.REQUIRED_DAILY_SUMMARY_HEADERS.joinToString(",")}
            2026-12-14,Ναι,2,90,5,2,3400,Ναι

            [${SpreadsheetSchema.SHEET_FEEDING_SLOTS}]
            ${SpreadsheetSchema.FEEDING_SLOTS_HEADERS.joinToString(",")}
            2026-12-14,1,08:00,40,Μικτό
            2026-12-14,2,12:00,50,Συμπλήρωμα
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val result = codec.parse(legacyCsv)
        assertTrue(result is SpreadsheetParseResult.Success)
        val record = (result as SpreadsheetParseResult.Success).data.records.single()
        assertEquals(90, record.supplementMl)
        assertEquals(45f, record.supplementPerFeedingMl!!, 0.001f)
    }

    private fun readZipEntries(bytes: ByteArray): Map<String, String> {
        val map = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    map[entry.name] = zis.readBytes().toString(StandardCharsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun buildCustomXlsx(
        sharedStringsXml: String,
        sheet1Xml: String,
        sheet2Xml: String,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, StandardCharsets.UTF_8).use { zip ->
            fun add(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(StandardCharsets.UTF_8))
                zip.closeEntry()
            }
            add(
                "xl/workbook.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="${SpreadsheetSchema.SHEET_DAILY_SUMMARY}" sheetId="1" r:id="rId1"/>
                    <sheet name="${SpreadsheetSchema.SHEET_FEEDING_SLOTS}" sheetId="2" r:id="rId2"/>
                  </sheets>
                </workbook>
                """.trimIndent(),
            )
            add(
                "xl/_rels/workbook.xml.rels",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
                </Relationships>
                """.trimIndent(),
            )
            add("xl/sharedStrings.xml", sharedStringsXml)
            add("xl/worksheets/sheet1.xml", sheet1Xml)
            add("xl/worksheets/sheet2.xml", sheet2Xml)
        }
        return out.toByteArray()
    }
}

private class NoOpBabyPhotoStore : BabyPhotoStore {
    override suspend fun importPhoto(sourceUriString: String): Result<String> = Result.success("")
    override suspend fun deletePhoto(photoPath: String) = Unit
    override suspend fun cleanupUnusedPhotos(activePhotoPath: String?) = Unit
    override suspend fun deleteAllPhotos() = Unit
}
