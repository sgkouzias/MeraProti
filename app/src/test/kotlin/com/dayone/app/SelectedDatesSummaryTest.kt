package com.dayone.app

import androidx.compose.ui.text.font.FontWeight
import com.dayone.app.domain.formatter.SelectedDatesShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.usecase.BuildSelectedDatesSummaryUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.calendar.CalendarViewModel
import com.dayone.app.ui.components.buildStyledSummaryText
import com.dayone.app.ui.timeseries.formatPointValue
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
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class SelectedDatesSummaryTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val buildSummary = BuildSelectedDatesSummaryUseCase()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleDayRecord(
        date: LocalDate,
        feedingCount: Int,
        supplementMl: Int,
        urineCount: Int,
        stoolCount: Int,
        weightGrams: Float? = null,
        isActualWeight: Boolean = false,
    ): DayRecord {
        val slots = List(feedingCount) { index ->
            FeedingSlot(
                id = index + 1L,
                dayDate = date,
                timeMinutesOfDay = index * 120,
                feedingType = if (index == 0 && supplementMl > 0) FeedingType.MIXED else FeedingType.BREAST,
                amountMl = if (index == 0 && supplementMl > 0) supplementMl else 0,
            )
        }
        return DayRecord(
            date = date,
            urineCount = urineCount,
            stoolCount = stoolCount,
            weightGrams = weightGrams,
            isActualWeightMeasurement = isActualWeight,
            feedingSlots = slots,
        )
    }

    @Test
    fun `contiguous selected dates aggregate totals KPI actual weight delta and format share summary`() {
        val d10 = LocalDate.of(2026, 12, 10)
        val d11 = LocalDate.of(2026, 12, 11)
        val d12 = LocalDate.of(2026, 12, 12)
        val birthDate = LocalDate.of(2026, 12, 1)

        val records = listOf(
            sampleDayRecord(d10, feedingCount = 8, supplementMl = 120, urineCount = 6, stoolCount = 2, weightGrams = 3350f, isActualWeight = true),
            sampleDayRecord(d11, feedingCount = 7, supplementMl = 140, urineCount = 5, stoolCount = 3),
            sampleDayRecord(d12, feedingCount = 5, supplementMl = 100, urineCount = 7, stoolCount = 2, weightGrams = 3450f, isActualWeight = true),
        )
        val birthWeight = WeightDisplay(grams = 3200f, isActual = true, measuredOnDate = birthDate)

        val summary = buildSummary(
            selectedDates = setOf(d12, d10, d11),
            records = records,
            priorActualWeightBeforeRange = null,
            birthActualWeight = birthWeight,
        )

        assertNotNull(summary)
        summary!!
        assertEquals(listOf(d10, d11, d12), summary.selectedDates)
        assertEquals(3, summary.selectedDaysCount)
        assertEquals(3, summary.loggedDaysCount)
        assertEquals(20, summary.totalFeedings)
        assertEquals(3, summary.totalMixedFeedings)
        assertEquals(360, summary.totalSupplementMl)
        assertEquals(18f, summary.supplementPerFeedingMl!!, 0.01f)
        assertEquals(18, summary.totalUrineCount)
        assertEquals(7, summary.totalStoolCount)
        assertTrue(summary.latestWeight!!.isActual)
        assertEquals(3450f, summary.latestWeight.grams, 0.01f)
        assertEquals(d12, summary.latestWeight.measuredOnDate)
        assertEquals(100, summary.latestWeightDelta?.deltaFromPreviousGrams)
        assertEquals(250, summary.latestWeightDelta?.deltaFromBirthGrams)

        val formatted = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                summary = summary,
            ),
        )

        val lines = formatted.lines()
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ ΜΑΡΙΑΣ", lines[0])
        assertEquals("Ημερομηνίες: 10/12 – 12/12/2026 (3 ημέρες)", lines[1])
        assertEquals("────────────────────", lines[2])
        assertTrue(lines[3].startsWith("• Θηλασμοί:"))
        assertFalse(formatted.contains("DayOne • Σύνοψη επιλεγμένων ημερών"))
        assertFalse(formatted.contains("Νεογνό:"))
        assertTrue(formatted.contains("• Θηλασμοί: 20 (17 μητρικά, 3 μικτοί)"))
        assertFalse(formatted.contains("(με μητρικό γάλα)"))
        assertTrue(formatted.contains("• Συμπλήρωμα: 360 ml (18 ml/θηλ.)"))
        assertTrue(formatted.contains("• Πάνες: Ούρηση 18 • Κένωση 7"))
        assertTrue(formatted.contains("πραγματική ζύγιση (12/12/2026)"))
        assertTrue(formatted.contains("+100 g από 10/12 • +250 g από γέννηση"))
        assertFalse(formatted.contains("Σημειώσεις:"))
    }

    @Test
    fun `non-contiguous selected dates exclude unselected days and format grouped runs cleanly`() {
        val d2 = LocalDate.of(2026, 12, 2)
        val d3 = LocalDate.of(2026, 12, 3)
        val d4 = LocalDate.of(2026, 12, 4)
        val d5 = LocalDate.of(2026, 12, 5)
        val d7 = LocalDate.of(2026, 12, 7)
        val d10 = LocalDate.of(2026, 12, 10)

        val records = listOf(
            sampleDayRecord(d2, feedingCount = 6, supplementMl = 120, urineCount = 4, stoolCount = 1),
            sampleDayRecord(d3, feedingCount = 99, supplementMl = 999, urineCount = 99, stoolCount = 99), // unselected
            sampleDayRecord(d5, feedingCount = 4, supplementMl = 80, urineCount = 5, stoolCount = 2),
            sampleDayRecord(d7, feedingCount = 50, supplementMl = 500, urineCount = 50, stoolCount = 50), // unselected
            sampleDayRecord(d10, feedingCount = 10, supplementMl = 200, urineCount = 6, stoolCount = 3),
        )

        val summary = buildSummary(
            selectedDates = setOf(d10, d2, d5),
            records = records,
            priorActualWeightBeforeRange = null,
        )!!

        assertEquals(3, summary.selectedDaysCount)
        assertEquals(3, summary.loggedDaysCount)
        assertEquals(20, summary.totalFeedings)
        assertEquals(400, summary.totalSupplementMl)
        assertEquals(20f, summary.supplementPerFeedingMl!!, 0.01f)
        assertEquals(15, summary.totalUrineCount)
        assertEquals(6, summary.totalStoolCount)

        assertEquals("02/12, 05/12, 10/12 (2026)", SummaryShareFormatter.formatSelectedDatesLabel(listOf(d10, d2, d5)))
        assertEquals("02/12–04/12, 10/12 (2026)", SummaryShareFormatter.formatSelectedDatesLabel(listOf(d2, d3, d4, d10)))

        val text = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = null, summary = summary),
        )
        val lines = text.lines()
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ", lines[0])
        assertEquals("Ημερομηνίες: 02/12, 05/12, 10/12 (2026) (3 ημέρες)", lines[1])
        assertEquals("────────────────────", lines[2])
        assertFalse(text.contains("Νεογνό:"))
        assertTrue(text.contains("• Θηλασμοί: 20 (17 μητρικά, 3 μικτοί)"))
        assertTrue(text.contains("• Συμπλήρωμα: 400 ml (20 ml/θηλ.)"))
    }

    @Test
    fun `zero supplement or zero feedings omits ml per feeding KPI`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)

        val zeroSupplementSummary = buildSummary(
            selectedDates = setOf(d1, d2),
            records = listOf(
                sampleDayRecord(d1, feedingCount = 6, supplementMl = 0, urineCount = 5, stoolCount = 2),
                sampleDayRecord(d2, feedingCount = 5, supplementMl = 0, urineCount = 4, stoolCount = 1),
            ),
            priorActualWeightBeforeRange = null,
        )!!
        assertNull(zeroSupplementSummary.supplementPerFeedingMl)
        val zeroSupplementText = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = null, summary = zeroSupplementSummary),
        )
        assertTrue(zeroSupplementText.contains("• Συμπλήρωμα: 0 ml"))
        assertFalse(zeroSupplementText.contains("ml/θηλ."))

        val zeroFeedingsSummary = buildSummary(
            selectedDates = setOf(d1),
            records = listOf(
                sampleDayRecord(d1, feedingCount = 0, supplementMl = 0, urineCount = 3, stoolCount = 1),
            ),
            priorActualWeightBeforeRange = null,
        )!!
        assertNull(zeroFeedingsSummary.supplementPerFeedingMl)
    }

    @Test
    fun `carry forward weight is distinguished from actual measurement when selected days have no weighing`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d4 = LocalDate.of(2026, 12, 4)
        val d5 = LocalDate.of(2026, 12, 5)
        val d8 = LocalDate.of(2026, 12, 8)

        val records = listOf(
            sampleDayRecord(d4, feedingCount = 6, supplementMl = 100, urineCount = 4, stoolCount = 1, weightGrams = 3380f, isActualWeight = true),
            sampleDayRecord(d5, feedingCount = 7, supplementMl = 140, urineCount = 5, stoolCount = 2),
            sampleDayRecord(d8, feedingCount = 8, supplementMl = 160, urineCount = 6, stoolCount = 2),
        )

        // Unselected d4 has actual weight inside span; selected d5 & d8 should carry it forward without delta
        val summaryFromSpanActual = buildSummary(
            selectedDates = setOf(d5, d8),
            records = records,
            priorActualWeightBeforeRange = WeightDisplay(3200f, isActual = true, measuredOnDate = d1),
        )!!
        assertNotNull(summaryFromSpanActual.latestWeight)
        assertFalse(summaryFromSpanActual.latestWeight!!.isActual)
        assertEquals(3380f, summaryFromSpanActual.latestWeight.grams, 0.01f)
        assertEquals(d4, summaryFromSpanActual.latestWeight.measuredOnDate)
        assertNull(summaryFromSpanActual.latestWeightDelta)

        val text = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = "Νίκος", summary = summaryFromSpanActual),
        )
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ ΝΙΚΟΥ", text.lines()[0])
        assertEquals("────────────────────", text.lines()[2])
        assertTrue(text.contains("από προηγούμενη ζύγιση (04/12/2026)"))
        assertFalse(text.contains("πραγματική ζύγιση"))

        // When no actual weight exists in span, falls back to priorActualWeightBeforeRange as carried-forward
        val summaryFromPrior = buildSummary(
            selectedDates = setOf(d5, d8),
            records = listOf(records[1], records[2]),
            priorActualWeightBeforeRange = WeightDisplay(3250f, isActual = true, measuredOnDate = d1),
        )!!
        assertFalse(summaryFromPrior.latestWeight!!.isActual)
        assertEquals(3250f, summaryFromPrior.latestWeight.grams, 0.01f)
        assertEquals(d1, summaryFromPrior.latestWeight.measuredOnDate)
    }

    @Test
    fun `missing weight produces clean fallback text`() {
        val d10 = LocalDate.of(2026, 12, 10)
        val summary = buildSummary(
            selectedDates = setOf(d10),
            records = listOf(sampleDayRecord(d10, feedingCount = 4, supplementMl = 60, urineCount = 3, stoolCount = 1)),
            priorActualWeightBeforeRange = null,
        )!!

        assertNull(summary.latestWeight)
        val text = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = null, summary = summary),
        )
        assertTrue(text.contains("• Βάρος: Δεν έχει καταχωρηθεί"))
    }

    @Test
    fun `handles empty selection single date partial logged days and cross-year formatting`() {
        assertNull(
            buildSummary(
                selectedDates = emptySet(),
                records = emptyList(),
                priorActualWeightBeforeRange = null,
            ),
        )

        val dec30 = LocalDate.of(2026, 12, 30)
        val dec31 = LocalDate.of(2026, 12, 31)
        val jan1 = LocalDate.of(2027, 1, 1)
        val jan2 = LocalDate.of(2027, 1, 2)

        assertEquals("30/12/2026", SummaryShareFormatter.formatSelectedDatesLabel(listOf(dec30)))
        assertEquals("30/12/2026 – 02/01/2027", SummaryShareFormatter.formatSelectedDatesLabel(listOf(dec30, dec31, jan1, jan2)))
        assertEquals("30/12/2026, 02/01/2027", SummaryShareFormatter.formatSelectedDatesLabel(listOf(dec30, jan2)))

        // Partial logged days (2 selected, 1 logged)
        val partialSummary = buildSummary(
            selectedDates = setOf(dec30, jan2),
            records = listOf(sampleDayRecord(dec30, feedingCount = 2, supplementMl = 30, urineCount = 2, stoolCount = 1)),
            priorActualWeightBeforeRange = null,
        )!!
        assertEquals(2, partialSummary.selectedDaysCount)
        assertEquals(1, partialSummary.loggedDaysCount)
        val partialText = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = null, summary = partialSummary),
        )
        assertTrue(partialText.contains("Ημερομηνίες: 30/12/2026, 02/01/2027 (2 ημέρες • 1 με καταγραφή)"))

        // Zero logged days
        val emptyLoggedSummary = buildSummary(
            selectedDates = setOf(dec30),
            records = emptyList(),
            priorActualWeightBeforeRange = null,
        )!!
        val emptyLoggedText = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = null, summary = emptyLoggedSummary),
        )
        assertTrue(emptyLoggedText.contains("Ημερομηνίες: 30/12/2026 (1 ημέρα • χωρίς καταγραφές)"))
    }

    @Test
    fun `CalendarViewModel manages multi-date selection across months and computes summary`() =
        runTest(testDispatcher) {
            val repo = FakeDayOneRepository()
            val today = LocalDate.of(2026, 12, 16)
            val prevMonthDate = today.minusMonths(1).withDayOfMonth(15)
            val prevMonthUnselectedDate = today.minusMonths(1).withDayOfMonth(16)
            val currentMonthDate1 = today.withDayOfMonth(1)
            val currentMonthDate2 = today.withDayOfMonth(2)

            repo.saveBabyProfile(
                BabyProfile(
                    name = "Μαρία",
                    gender = BabyGender.GIRL,
                    birthDate = prevMonthDate.minusDays(5),
                    isOnboardingCompleted = true,
                ),
            )
            repo.importDayRecords(
                records = listOf(
                    DayRecord(
                        date = prevMonthDate,
                        urineCount = 4,
                        stoolCount = 1,
                        weightGrams = 3200f,
                        isActualWeightMeasurement = true,
                        feedingSlots = List(5) { idx ->
                            FeedingSlot(
                                id = idx + 1L,
                                dayDate = prevMonthDate,
                                timeMinutesOfDay = if (idx == 0) 9 * 60 + 30 else (idx + 1) * 120,
                                feedingType = if (idx == 0) FeedingType.MIXED else FeedingType.BREAST,
                                amountMl = if (idx == 0) 100 else 0,
                                note = if (idx == 0) "  Σημείωση προηγούμενου μήνα " else "",
                            )
                        },
                    ),
                    DayRecord(
                        date = prevMonthUnselectedDate,
                        urineCount = 3,
                        stoolCount = 1,
                        feedingSlots = listOf(
                            FeedingSlot(
                                id = 99L,
                                dayDate = prevMonthUnselectedDate,
                                timeMinutesOfDay = 11 * 60,
                                feedingType = FeedingType.BREAST,
                                note = "Μη επιλεγμένη ημέρα",
                            ),
                        ),
                    ),
                    sampleDayRecord(currentMonthDate1, feedingCount = 6, supplementMl = 120, urineCount = 5, stoolCount = 2),
                    DayRecord(
                        date = currentMonthDate2,
                        urineCount = 6,
                        stoolCount = 2,
                        weightGrams = 3350f,
                        isActualWeightMeasurement = true,
                        feedingSlots = List(9) { idx ->
                            FeedingSlot(
                                id = idx + 20L,
                                dayDate = currentMonthDate2,
                                timeMinutesOfDay = if (idx == 0) 14 * 60 + 15 else (idx + 1) * 90,
                                feedingType = if (idx == 0) FeedingType.MIXED else FeedingType.BREAST,
                                amountMl = if (idx == 0) 180 else 0,
                                note = if (idx == 0) "Σημείωση τρέχοντος μήνα" else "   ",
                            )
                        },
                    ),
                ),
                strategy = com.dayone.app.domain.spreadsheet.ImportStrategy.REPLACE_ALL,
            )

            val vm = CalendarViewModel(
                repository = repo,
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
                todayProvider = { today },
            )
            val collectJob = backgroundScope.launch { vm.uiState.collect() }

            assertFalse(vm.uiState.value.isSelectionMode)
            assertTrue(vm.uiState.value.selectedDates.isEmpty())
            assertNull(vm.uiState.value.selectedDatesSummary)

            // Long-press start on day 1 of current month
            vm.onStartSelectionWithDate(currentMonthDate1)
            assertTrue(vm.uiState.value.isSelectionMode)
            assertEquals(setOf(currentMonthDate1), vm.uiState.value.selectedDates)
            assertTrue(vm.uiState.value.cells.single { it.date == currentMonthDate1 }.isSelected)

            // Drag-add day 2 of current month
            vm.onSetDateSelected(currentMonthDate2, selected = true)
            assertEquals(setOf(currentMonthDate1, currentMonthDate2), vm.uiState.value.selectedDates)
            assertEquals(15, vm.uiState.value.selectedDatesSummary?.totalFeedings)
            assertEquals(300, vm.uiState.value.selectedDatesSummary?.totalSupplementMl)

            // Navigate to previous month and add a date across months
            vm.onPreviousMonth()
            assertEquals(YearMonth.from(prevMonthDate), vm.uiState.value.displayedMonth)
            vm.onToggleDateSelection(prevMonthDate)
            assertEquals(setOf(prevMonthDate, currentMonthDate1, currentMonthDate2), vm.uiState.value.selectedDates)
            assertEquals(20, vm.uiState.value.selectedDatesSummary?.totalFeedings)
            assertEquals(400, vm.uiState.value.selectedDatesSummary?.totalSupplementMl)
            assertEquals(20f, vm.uiState.value.selectedDatesSummary?.supplementPerFeedingMl!!, 0.01f)
            assertEquals(150, vm.uiState.value.selectedDatesSummary?.latestWeightDelta?.deltaFromPreviousGrams)
            val crossMonthSummaryText = vm.uiState.value.selectedDatesShareSummaryText
            assertNotNull(crossMonthSummaryText)
            crossMonthSummaryText!!
            val crossMonthLines = crossMonthSummaryText.lines()
            assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ ΜΑΡΙΑΣ", crossMonthLines[0])
            assertTrue(crossMonthLines[1].startsWith("Ημερομηνίες: "))
            assertEquals("────────────────────", crossMonthLines[2])
            assertTrue(crossMonthSummaryText.indexOf("Σημειώσεις:") > crossMonthSummaryText.indexOf("• Βάρος:"))
            assertTrue(crossMonthSummaryText.contains("Σημείωση προηγούμενου μήνα"))
            assertTrue(crossMonthSummaryText.contains("Σημείωση τρέχοντος μήνα"))
            assertFalse(crossMonthSummaryText.contains("Μη επιλεγμένη ημέρα"))
            assertTrue(
                crossMonthSummaryText.indexOf("Σημείωση προηγούμενου μήνα") <
                    crossMonthSummaryText.indexOf("Σημείωση τρέχοντος μήνα"),
            )

            // Toggle one off, then clear all
            vm.onToggleDateSelection(prevMonthDate)
            assertEquals(2, vm.uiState.value.selectedDatesCount)

            vm.onClearSelection()
            assertFalse(vm.uiState.value.isSelectionMode)
            assertTrue(vm.uiState.value.selectedDates.isEmpty())
            assertNull(vm.uiState.value.selectedDatesSummary)
            assertNull(vm.uiState.value.selectedDatesShareSummaryText)
            assertTrue(vm.uiState.value.cells.none { it.isSelected })

            collectJob.cancel()
        }

    @Test
    fun `selected dates summary collects chronological non-blank notes only from selected dates`() {
        val d10 = LocalDate.of(2026, 12, 10)
        val d11 = LocalDate.of(2026, 12, 11)
        val d12 = LocalDate.of(2026, 12, 12)

        val records = listOf(
            DayRecord(
                date = d12,
                urineCount = 5,
                stoolCount = 2,
                feedingSlots = listOf(
                    FeedingSlot(
                        id = 1L,
                        dayDate = d12,
                        timeMinutesOfDay = 19 * 60 + 20,
                        feedingType = FeedingType.SUPPLEMENT,
                        amountMl = 60,
                        note = "  Βραδινό  ",
                    ),
                    FeedingSlot(
                        id = 2L,
                        dayDate = d12,
                        timeMinutesOfDay = 8 * 60 + 5,
                        feedingType = FeedingType.BREAST,
                        note = "Πρωινό",
                    ),
                ),
            ),
            DayRecord(
                date = d11,
                urineCount = 4,
                stoolCount = 1,
                feedingSlots = listOf(
                    FeedingSlot(
                        id = 3L,
                        dayDate = d11,
                        timeMinutesOfDay = 12 * 60,
                        feedingType = FeedingType.BREAST,
                        note = "Δεν πρέπει να εμφανιστεί",
                    ),
                ),
            ),
            DayRecord(
                date = d10,
                urineCount = 6,
                stoolCount = 2,
                feedingSlots = listOf(
                    FeedingSlot(
                        id = 4L,
                        dayDate = d10,
                        timeMinutesOfDay = 7 * 60 + 30,
                        feedingType = FeedingType.MIXED,
                        amountMl = 40,
                        note = "   ",
                    ),
                    FeedingSlot(
                        id = 5L,
                        dayDate = d10,
                        timeMinutesOfDay = 15 * 60 + 45,
                        feedingType = FeedingType.BREAST,
                        note = " Μετά τον ύπνο ",
                    ),
                ),
            ),
        )

        val summary = buildSummary(
            selectedDates = setOf(d12, d10),
            records = records,
            priorActualWeightBeforeRange = null,
        )!!

        val text = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = "Μαρία", summary = summary),
        )

        assertFalse(text.contains("Δεν πρέπει να εμφανιστεί"))
        val weightIndex = text.indexOf("• Βάρος:")
        val notesIndex = text.indexOf("Σημειώσεις:")
        assertTrue(weightIndex >= 0)
        assertTrue(notesIndex > weightIndex)

        val expectedNotes = listOf(
            "Σημειώσεις:",
            "• 10/12 15:45 — Μετά τον ύπνο",
            "• 12/12 08:05 — Πρωινό",
            "• 12/12 19:20 — Βραδινό",
        ).joinToString("\n")
        assertEquals(expectedNotes, text.substring(notesIndex))
    }

    @Test
    fun `selected dates summary across years formats full date with time in chronological order`() {
        val dec31 = LocalDate.of(2026, 12, 31)
        val jan1 = LocalDate.of(2027, 1, 1)

        val records = listOf(
            DayRecord(
                date = jan1,
                feedingSlots = listOf(
                    FeedingSlot(
                        id = 1L,
                        dayDate = jan1,
                        timeMinutesOfDay = 6 * 60,
                        feedingType = FeedingType.BREAST,
                        note = "Πρώτο πρωινό",
                    ),
                ),
            ),
            DayRecord(
                date = dec31,
                feedingSlots = listOf(
                    FeedingSlot(
                        id = 2L,
                        dayDate = dec31,
                        timeMinutesOfDay = 23 * 60 + 15,
                        feedingType = FeedingType.SUPPLEMENT,
                        amountMl = 50,
                        note = "Τελευταίο τάισμα",
                    ),
                ),
            ),
        )

        val summary = buildSummary(
            selectedDates = setOf(jan1, dec31),
            records = records,
            priorActualWeightBeforeRange = null,
        )!!

        val text = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = null, summary = summary),
        )
        val notesIndex = text.indexOf("Σημειώσεις:")
        assertTrue(notesIndex > text.indexOf("• Βάρος:"))
        assertEquals(
            "Σημειώσεις:\n• 31/12/2026 23:15 — Τελευταίο τάισμα\n• 01/01/2027 06:00 — Πρώτο πρωινό",
            text.substring(notesIndex),
        )
    }

    @Test
    fun `formatPointValue formats all metrics cleanly including Greek singular and plural`() {
        assertEquals("6 θηλασμοί", formatPointValue(TimeSeriesMetric.FEEDINGS, 6f))
        assertEquals("1 θηλασμός", formatPointValue(TimeSeriesMetric.FEEDINGS, 1f))
        assertEquals("0 θηλασμοί", formatPointValue(TimeSeriesMetric.FEEDINGS, 0f))
        assertEquals("120 ml", formatPointValue(TimeSeriesMetric.SUPPLEMENT_ML, 120f))
        assertEquals("38,8 ml / θηλασμό", formatPointValue(TimeSeriesMetric.SUPPLEMENT_PER_FEEDING, 38.75f))
        assertEquals("Χωρίς συμπλήρωμα", formatPointValue(TimeSeriesMetric.SUPPLEMENT_PER_FEEDING, null))
        assertEquals("1 κένωση", formatPointValue(TimeSeriesMetric.STOOL_COUNT, 1f))
        assertEquals("3 κενώσεις", formatPointValue(TimeSeriesMetric.STOOL_COUNT, 3f))
        assertEquals("1 ούρηση", formatPointValue(TimeSeriesMetric.URINE_COUNT, 1f))
        assertEquals("5 ουρήσεις", formatPointValue(TimeSeriesMetric.URINE_COUNT, 5f))
        assertEquals("Χωρίς καταχώρηση", formatPointValue(TimeSeriesMetric.WEIGHT, null))
        assertTrue(formatPointValue(TimeSeriesMetric.WEIGHT, 3450f).contains("3.450 g"))
    }

    @Test
    fun `formatSelectedDatesSummary formats uppercase genitive header and divider across name and gender variants`() {
        val d9 = LocalDate.of(2026, 12, 9)
        val d10 = LocalDate.of(2026, 12, 10)
        val d11 = LocalDate.of(2026, 12, 11)
        val d12 = LocalDate.of(2026, 12, 12)
        val selected = setOf(d9, d10, d11, d12)
        val summary = buildSummary(
            selectedDates = selected,
            records = listOf(
                sampleDayRecord(d9, feedingCount = 5, supplementMl = 60, urineCount = 4, stoolCount = 1),
                sampleDayRecord(d10, feedingCount = 6, supplementMl = 80, urineCount = 5, stoolCount = 2),
                sampleDayRecord(d11, feedingCount = 5, supplementMl = 40, urineCount = 4, stoolCount = 1),
                sampleDayRecord(d12, feedingCount = 4, supplementMl = 20, urineCount = 5, stoolCount = 2),
            ),
            priorActualWeightBeforeRange = null,
        )!!

        val girlWithGender = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                summary = summary,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ ΜΑΡΙΑΣ", girlWithGender.lines()[0])
        assertEquals("Ημερομηνίες: 09/12 – 12/12/2026 (4 ημέρες)", girlWithGender.lines()[1])
        assertEquals("────────────────────", girlWithGender.lines()[2])

        val girlWithoutGender = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = "Μαρία",
                babyGender = null,
                summary = summary,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ ΜΑΡΙΑΣ", girlWithoutGender.lines()[0])
        assertEquals("Ημερομηνίες: 09/12 – 12/12/2026 (4 ημέρες)", girlWithoutGender.lines()[1])
        assertEquals("────────────────────", girlWithoutGender.lines()[2])

        val boyWithGender = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = "Γιάννης",
                babyGender = BabyGender.BOY,
                summary = summary,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ ΓΙΑΝΝΗ", boyWithGender.lines()[0])

        val blankName = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = "   ",
                babyGender = BabyGender.GIRL,
                summary = summary,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ", blankName.lines()[0])
        assertEquals("Ημερομηνίες: 09/12 – 12/12/2026 (4 ημέρες)", blankName.lines()[1])
        assertEquals("────────────────────", blankName.lines()[2])

        val nullName = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = null,
                babyGender = null,
                summary = summary,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ", nullName.lines()[0])

        val accentedInitial = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = "Άννα",
                babyGender = BabyGender.GIRL,
                summary = summary,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ ΑΝΝΑΣ", accentedInitial.lines()[0])

        val withDialytikaAndTonos = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = "Μαΐα",
                babyGender = BabyGender.GIRL,
                summary = summary,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ ΜΑΪΑΣ", withDialytikaAndTonos.lines()[0])

        val foreignFallback = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = "Emma",
                babyGender = BabyGender.GIRL,
                summary = summary,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ EMMA", foreignFallback.lines()[0])
    }

    @Test
    fun `buildStyledSummaryText bolds first two lines of selected dates summary while preserving plain text`() {
        val d9 = LocalDate.of(2026, 12, 9)
        val d10 = LocalDate.of(2026, 12, 10)
        val d11 = LocalDate.of(2026, 12, 11)
        val d12 = LocalDate.of(2026, 12, 12)
        val summary = buildSummary(
            selectedDates = setOf(d9, d10, d11, d12),
            records = listOf(
                sampleDayRecord(d9, feedingCount = 4, supplementMl = 0, urineCount = 4, stoolCount = 1),
                sampleDayRecord(d10, feedingCount = 5, supplementMl = 0, urineCount = 5, stoolCount = 1),
                sampleDayRecord(d11, feedingCount = 5, supplementMl = 0, urineCount = 4, stoolCount = 2),
                sampleDayRecord(d12, feedingCount = 6, supplementMl = 0, urineCount = 5, stoolCount = 1),
            ),
            priorActualWeightBeforeRange = null,
        )!!

        val summaryText = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                summary = summary,
            ),
        )

        val styled = buildStyledSummaryText(summaryText, boldLineCount = 2)
        assertEquals(summaryText, styled.text)
        assertEquals(2, styled.spanStyles.size)

        val boldSpans = styled.spanStyles.map {
            it.item.fontWeight to styled.text.substring(it.start, it.end)
        }
        assertEquals(
            listOf(
                FontWeight.Bold to "ΣΥΝΟΨΗ ΕΠΙΛΕΓΜΕΝΩΝ ΗΜΕΡΩΝ ΜΑΡΙΑΣ",
                FontWeight.Bold to "Ημερομηνίες: 09/12 – 12/12/2026 (4 ημέρες)",
            ),
            boldSpans,
        )
        assertEquals("────────────────────", styled.text.lines()[2])
    }

    @Test
    fun `selected dates summary includes mixed feedings for 0, 1, and 5 of 10 and ignores unselected days`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)
        val dUnselected = LocalDate.of(2026, 12, 3)

        fun buildForMixed(mixedCount: Int) = buildSummary(
            selectedDates = setOf(d1, d2),
            records = listOf(
                DayRecord(
                    date = d1,
                    feedingSlots = List(6) { idx ->
                        FeedingSlot(
                            id = idx + 1L,
                            dayDate = d1,
                            timeMinutesOfDay = idx * 120,
                            feedingType = if (idx < mixedCount) FeedingType.MIXED else FeedingType.BREAST,
                        )
                    },
                ),
                DayRecord(
                    date = d2,
                    feedingSlots = List(4) { idx ->
                        val globalIdx = idx + 6
                        FeedingSlot(
                            id = globalIdx + 1L,
                            dayDate = d2,
                            timeMinutesOfDay = idx * 120,
                            feedingType = if (globalIdx < mixedCount) FeedingType.MIXED else FeedingType.SUPPLEMENT,
                            amountMl = 30,
                        )
                    },
                ),
                DayRecord(
                    date = dUnselected,
                    feedingSlots = List(3) { idx ->
                        FeedingSlot(
                            id = 100L + idx,
                            dayDate = dUnselected,
                            timeMinutesOfDay = idx * 120,
                            feedingType = FeedingType.MIXED,
                            amountMl = 50,
                        )
                    },
                ),
            ),
            priorActualWeightBeforeRange = null,
        )!!

        val zeroSummary = buildForMixed(0)
        assertEquals(0, zeroSummary.totalMixedFeedings)
        assertEquals(FeedingBreakdown(breastOnly = 6, formulaOnly = 4, mixed = 0), zeroSummary.feedingBreakdown)
        val zeroInput = SelectedDatesShareSummaryInput(babyName = null, summary = zeroSummary)
        assertTrue(
            SummaryShareFormatter.formatSelectedDatesSummary(zeroInput).lines()
                .contains("• Θηλασμοί: 10 (6 μητρικά, 4 συμπλήρωμα)"),
        )
        assertTrue(
            SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(zeroInput).lines()
                .contains("• Θηλασμοί: 10 (6 μητρικά, 4 συμπλήρωμα)"),
        )
        assertFalse(SummaryShareFormatter.formatSelectedDatesSummary(zeroInput).contains("(με μητρικό γάλα)"))

        val oneSummary = buildForMixed(1)
        assertEquals(1, oneSummary.totalMixedFeedings)
        assertEquals(FeedingBreakdown(breastOnly = 5, formulaOnly = 4, mixed = 1), oneSummary.feedingBreakdown)
        val oneInput = SelectedDatesShareSummaryInput(babyName = null, summary = oneSummary)
        assertTrue(
            SummaryShareFormatter.formatSelectedDatesSummary(oneInput).lines()
                .contains("• Θηλασμοί: 10 (5 μητρικά, 4 συμπλήρωμα, 1 μικτός)"),
        )
        assertTrue(
            SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(oneInput).lines()
                .contains("• Θηλασμοί: 10 (5 μητρικά, 4 συμπλήρωμα, 1 μικτός)"),
        )

        val fiveSummary = buildForMixed(5)
        assertEquals(5, fiveSummary.totalMixedFeedings)
        assertEquals(FeedingBreakdown(breastOnly = 1, formulaOnly = 4, mixed = 5), fiveSummary.feedingBreakdown)
        val fiveInput = SelectedDatesShareSummaryInput(babyName = null, summary = fiveSummary)
        assertTrue(
            SummaryShareFormatter.formatSelectedDatesSummary(fiveInput).lines()
                .contains("• Θηλασμοί: 10 (1 μητρικό, 4 συμπλήρωμα, 5 μικτοί)"),
        )
        assertTrue(
            SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(fiveInput).lines()
                .contains("• Θηλασμοί: 10 (1 μητρικό, 4 συμπλήρωμα, 5 μικτοί)"),
        )
    }
}
