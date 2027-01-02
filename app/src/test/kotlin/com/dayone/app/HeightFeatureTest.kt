package com.dayone.app

import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.HeightFormatter
import com.dayone.app.domain.formatter.HeightInputParseResult
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SelectedDatesShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.HeightDeltaSummary
import com.dayone.app.domain.model.HeightDisplay
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.domain.spreadsheet.SpreadsheetExportFormatter
import com.dayone.app.domain.spreadsheet.SpreadsheetSchema
import com.dayone.app.domain.spreadsheet.SpreadsheetFileFormat
import com.dayone.app.domain.spreadsheet.SpreadsheetParseResult
import com.dayone.app.domain.usecase.BuildSelectedDatesSummaryUseCase
import com.dayone.app.domain.usecase.BuildTimeSeriesUseCase
import com.dayone.app.domain.usecase.ComputeHeightDeltaUseCase
import com.dayone.app.domain.usecase.DetectHistoricalRecordsUseCase
import com.dayone.app.domain.usecase.ManageFeedingSlotUseCase
import com.dayone.app.domain.usecase.RecordExtremumType
import com.dayone.app.domain.usecase.ResolveHeightCarryForwardUseCase
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.domain.usecase.SaveDayRecordUseCase
import com.dayone.app.domain.usecase.SaveRecordResult
import com.dayone.app.domain.validation.DayOneValidator
import com.dayone.app.domain.validation.ValidationError
import com.dayone.app.domain.validation.ValidationResult
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.dayentry.DayEntryViewModel
import com.dayone.app.ui.share.ChartShareCardRenderer
import com.dayone.app.ui.share.ChartShareInput
import com.dayone.app.ui.share.DaySummaryCardRenderer
import com.dayone.app.ui.share.DaySummaryShareManager
import com.dayone.app.ui.timeseries.MetricSummaryStats
import com.dayone.app.ui.timeseries.computeYBounds
import com.dayone.app.ui.timeseries.formatPointValue
import com.dayone.app.ui.timeseries.formatStatValue
import com.dayone.app.ui.timeseries.formatYAxisTick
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
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class HeightFeatureTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val athensZone: ZoneId = ZoneId.of("Europe/Athens")
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-12-26T09:30:00Z"), athensZone)
    private val today: LocalDate = LocalDate.of(2026, 12, 26)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `HeightFormatter formats below 100cm as integer cm and at or above 100cm as Greek meters`() {
        assertEquals("0 cm", HeightFormatter.formatHeight(0))
        assertEquals("0 cm", HeightFormatter.formatHeight(-50))
        assertEquals("30 cm", HeightFormatter.formatHeight(300))
        assertEquals("52 cm", HeightFormatter.formatHeight(520))
        assertEquals("74 cm", HeightFormatter.formatHeight(740))
        assertEquals("99 cm", HeightFormatter.formatHeight(990))
        assertEquals("99 cm", HeightFormatter.formatHeight(994))
        // Rounding promotion: 99.5 cm -> 1,00 m (never "100 cm")
        assertEquals("1,00 m", HeightFormatter.formatHeight(995))
        assertEquals("1,00 m", HeightFormatter.formatHeight(999))
        assertEquals("1,00 m", HeightFormatter.formatHeight(1000))
        assertEquals("1,05 m", HeightFormatter.formatHeight(1050))
        assertEquals("1,50 m", HeightFormatter.formatHeight(1500))

        assertEquals("0 cm", HeightFormatter.formatHeightFromCm(Float.NaN))
        assertEquals("52 cm", HeightFormatter.formatHeightFromCm(52.4f))
        assertEquals("1,00 m", HeightFormatter.formatHeightFromCm(100f))
        assertEquals("1,05 m", HeightFormatter.formatHeightFromCm(105f))
    }

    @Test
    fun `HeightFormatter formats signed deltas and compact delta summaries consistently`() {
        assertEquals("0 cm", HeightFormatter.formatSignedDelta(0))
        assertEquals("0 cm", HeightFormatter.formatSignedDelta(3))
        assertEquals("+3 cm", HeightFormatter.formatSignedDelta(30))
        assertEquals("-2 cm", HeightFormatter.formatSignedDelta(-20))
        assertEquals("+1,00 m", HeightFormatter.formatSignedDelta(996))
        assertEquals("+1,00 m", HeightFormatter.formatSignedDelta(1000))
        assertEquals("+1,05 m", HeightFormatter.formatSignedDelta(1050))
        assertEquals("-1,02 m", HeightFormatter.formatSignedDelta(-1020))

        val sameAsBirth = HeightDeltaSummary(
            currentHeightMm = 560,
            currentDate = LocalDate.of(2026, 12, 20),
            previousActualHeightMm = 520,
            previousActualDate = LocalDate.of(2026, 12, 1),
            deltaFromPreviousMm = 40,
            birthHeightMm = 520,
            birthDate = LocalDate.of(2026, 12, 1),
            deltaFromBirthMm = 40,
        )
        assertEquals("+4 cm από γέννηση", HeightFormatter.formatDeltaCompact(sameAsBirth))

        val distinctPrevAndBirth = HeightDeltaSummary(
            currentHeightMm = 1050,
            currentDate = LocalDate.of(2026, 12, 20),
            previousActualHeightMm = 1020,
            previousActualDate = LocalDate.of(2026, 12, 10),
            deltaFromPreviousMm = 30,
            birthHeightMm = 520,
            birthDate = LocalDate.of(2026, 12, 1),
            deltaFromBirthMm = 530,
        )
        assertEquals("+3 cm από 10/12 • +53 cm από γέννηση", HeightFormatter.formatDeltaCompact(distinctPrevAndBirth))
    }

    @Test
    fun `HeightFormatter parseInputCm handles comma dot empty invalid and non-positive inputs`() {
        assertEquals(HeightInputParseResult.Empty, HeightFormatter.parseInputCm(""))
        assertEquals(HeightInputParseResult.Empty, HeightFormatter.parseInputCm("   "))
        assertEquals(HeightInputParseResult.InvalidFormat, HeightFormatter.parseInputCm("NaN"))
        assertEquals(HeightInputParseResult.InvalidFormat, HeightFormatter.parseInputCm("abc"))
        assertEquals(HeightInputParseResult.InvalidFormat, HeightFormatter.parseInputCm("52..5"))
        assertEquals(HeightInputParseResult.NonPositive, HeightFormatter.parseInputCm("0"))
        assertEquals(HeightInputParseResult.NonPositive, HeightFormatter.parseInputCm("-52"))
        assertEquals(HeightInputParseResult.Parsed(520), HeightFormatter.parseInputCm("52"))
        assertEquals(HeightInputParseResult.Parsed(525), HeightFormatter.parseInputCm("52,5"))
        assertEquals(HeightInputParseResult.Parsed(525), HeightFormatter.parseInputCm("52.5"))
        assertEquals(HeightInputParseResult.Parsed(1050), HeightFormatter.parseInputCm(" 105 "))
        assertEquals("52", HeightFormatter.formatInputCm(520))
        assertEquals("52,5", HeightFormatter.formatInputCm(525))
        assertEquals("105", HeightFormatter.formatInputCm(1050))
    }

    @Test
    fun `validator and SaveDayRecordUseCase enforce height bounds and future guard`() = runTest {
        val validator = DayOneValidator(fixedClock)
        val repo = FakeDayOneRepository()
        val saveRecord = SaveDayRecordUseCase(repo, validator)

        // Rejected values
        assertEquals(ValidationResult.Invalid(ValidationError.INVALID_HEIGHT_CM), validator.validateHeightCm(0f))
        assertEquals(ValidationResult.Invalid(ValidationError.INVALID_HEIGHT_CM), validator.validateHeightCm(-50f))
        assertEquals(ValidationResult.Invalid(ValidationError.INVALID_HEIGHT_CM), validator.validateHeightCm(Float.NaN))
        assertEquals(ValidationResult.Invalid(ValidationError.HEIGHT_OUT_OF_RANGE), validator.validateHeightCm(5f))
        assertEquals(ValidationResult.Invalid(ValidationError.HEIGHT_OUT_OF_RANGE), validator.validateHeightCm(29.9f))
        assertEquals(ValidationResult.Invalid(ValidationError.HEIGHT_OUT_OF_RANGE), validator.validateHeightCm(150.1f))
        assertEquals(ValidationResult.Invalid(ValidationError.HEIGHT_OUT_OF_RANGE), validator.validateHeightCm(250f))

        assertEquals(
            SaveRecordResult.Error(ValidationError.HEIGHT_OUT_OF_RANGE),
            saveRecord(DayRecord(date = today, heightMm = 50)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.HEIGHT_OUT_OF_RANGE),
            saveRecord(DayRecord(date = today, heightMm = 2500)),
        )
        assertEquals(
            SaveRecordResult.Error(ValidationError.FUTURE_DATE_NOT_ALLOWED),
            saveRecord(DayRecord(date = today.plusDays(1), heightMm = 520)),
        )

        // Exact boundaries accepted
        assertEquals(
            SaveRecordResult.Success,
            saveRecord(DayRecord(date = today.minusDays(1), heightMm = 300, isActualHeightMeasurement = false)),
        )
        assertTrue(repo.observeDayRecord(today.minusDays(1)).first()!!.isActualHeightMeasurement)

        assertEquals(
            SaveRecordResult.Success,
            saveRecord(DayRecord(date = today, heightMm = 1500)),
        )
        assertEquals(1500, repo.observeDayRecord(today).first()!!.heightMm)
    }

    @Test
    fun `detectHeightJumpWarning flags extreme decreases and sharp increases without blocking`() {
        val validator = DayOneValidator(fixedClock)
        val prev = HeightDisplay(heightMm = 520, isActual = true, measuredOnDate = today.minusDays(10))

        // Normal growth: no warning
        assertNull(validator.detectHeightJumpWarning(535, today, prev))

        // Decrease >= 2 cm: warning
        val decreaseWarn = validator.detectHeightJumpWarning(495, today, prev)
        assertNotNull(decreaseWarn)
        assertEquals(-25, decreaseWarn!!.deltaMm)

        // Sharp increase >= 8 cm within <= 30 days: warning
        val shortTermWarn = validator.detectHeightJumpWarning(600, today, prev)
        assertNotNull(shortTermWarn)
        assertEquals(80, shortTermWarn!!.deltaMm)

        // Single jump >= 15 cm regardless of interval: warning
        val longAgo = HeightDisplay(heightMm = 520, isActual = true, measuredOnDate = today.minusDays(180))
        val extremeJumpWarn = validator.detectHeightJumpWarning(670, today, longAgo)
        assertNotNull(extremeJumpWarn)
        assertEquals(150, extremeJumpWarn!!.deltaMm)

        // Moderate growth over 180 days: no warning
        assertNull(validator.detectHeightJumpWarning(660, today, longAgo))

        // Carried-forward prior does not trigger warning
        val carried = prev.copy(isActual = false)
        assertNull(validator.detectHeightJumpWarning(700, today, carried))
    }

    @Test
    fun `DayEntryViewModel saves valid height with non-blocking jump warning and preserves peer measurements on clear`() =
        runTest {
            val prevDate = today.minusDays(5)
            val repo = FakeDayOneRepository()
            repo.saveDayRecord(
                DayRecord(
                    date = prevDate,
                    heightMm = 520,
                    isActualHeightMeasurement = true,
                ),
            )
            val validator = DayOneValidator(fixedClock)
            val vm = DayEntryViewModel(
                initialDate = today,
                repository = repo,
                manageFeedingSlot = ManageFeedingSlotUseCase(repo, validator),
                saveDayRecord = SaveDayRecordUseCase(repo, validator),
                resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
                clock = fixedClock,
            )

            // Unrealistic input shows validation error and blocks save
            vm.onHeightCmChange("250")
            assertNotNull(vm.uiState.value.heightValidationError)
            assertTrue(vm.uiState.value.hasUnsavedChanges)
            vm.onSaveRecord()
            assertNull(repo.observeDayRecord(today).first()?.heightMm)

            // Valid value with extreme jump shows warning but ALLOWS save
            vm.onWeightGramsChange("3600")
            vm.onHeightCmChange("105")
            assertNull(vm.uiState.value.heightValidationError)
            assertNotNull(vm.uiState.value.heightJumpWarningMessage)
            assertEquals("1,05 m", vm.uiState.value.previewHeightLabel)
            vm.onSaveRecord()
            assertFalse(vm.uiState.value.hasUnsavedChanges)
            assertEquals(1050, repo.observeDayRecord(today).first()?.heightMm)
            assertEquals(3600f, repo.observeDayRecord(today).first()?.weightGrams)

            // Clearing weight preserves height
            vm.onClearTodayWeight()
            val afterClearWeight = repo.observeDayRecord(today).first()!!
            assertNull(afterClearWeight.weightGrams)
            assertFalse(afterClearWeight.isActualWeightMeasurement)
            assertEquals(1050, afterClearWeight.heightMm)
            assertTrue(afterClearWeight.isActualHeightMeasurement)

            // Re-save weight, then clearing height preserves weight
            vm.onWeightGramsChange("3650")
            vm.onSaveRecord()
            vm.onClearTodayHeight()
            val afterClearHeight = repo.observeDayRecord(today).first()!!
            assertNull(afterClearHeight.heightMm)
            assertFalse(afterClearHeight.isActualHeightMeasurement)
            assertEquals(3650f, afterClearHeight.weightGrams)
            assertTrue(afterClearHeight.isActualWeightMeasurement)
        }

    @Test
    fun `carry forward, deltas, and all summaries (day, month, selected, PNG card model) include height`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d10 = LocalDate.of(2026, 12, 10)
        val d15 = LocalDate.of(2026, 12, 15)
        val birthHeight = HeightDisplay(520, isActual = true, measuredOnDate = d1)
        val r1 = DayRecord(date = d1, heightMm = 520, isActualHeightMeasurement = true)
        val r10 = DayRecord(date = d10, heightMm = 550, isActualHeightMeasurement = true)
        val r15 = DayRecord(date = d15, heightMm = 1050, isActualHeightMeasurement = true)

        val resolved = ResolveHeightCarryForwardUseCase().resolveSeries(
            dates = listOf(d1, d1.plusDays(1), d10),
            recordsByDate = mapOf(d1 to r1, d10 to r10),
            priorActualHeight = null,
        )
        assertTrue(resolved[d1]!!.isActual)
        assertFalse(resolved[d1.plusDays(1)]!!.isActual)
        assertEquals(520, resolved[d1.plusDays(1)]!!.heightMm)
        assertTrue(resolved[d10]!!.isActual)

        val delta = ComputeHeightDeltaUseCase().computeForActualDay(
            record = r15,
            priorActualHeight = r10.actualHeightDisplay,
            birthActualHeight = birthHeight,
        )
        assertNotNull(delta)
        assertEquals(500, delta!!.deltaFromPreviousMm)
        assertEquals(530, delta.deltaFromBirthMm)

        // Day summary text + compact + PNG card model
        val dayInput = DayShareSummaryInput(
            babyName = "Μαρία",
            babyGender = BabyGender.GIRL,
            date = d15,
            feedingCount = 6,
            totalSupplementMl = 0,
            urineCount = 5,
            stoolCount = 2,
            weightDisplay = null,
            weightDelta = null,
            heightDisplay = r15.actualHeightDisplay,
            heightDelta = delta,
        )
        val dayText = SummaryShareFormatter.formatDaySummary(dayInput)
        assertTrue(dayText.contains("• Ύψος: 1,05 m — πραγματική μέτρηση (+50 cm από 10/12 • +53 cm από γέννηση)"))
        val dayCompact = SummaryShareFormatter.formatDaySummaryCompactChat(dayInput)
        assertTrue(dayCompact.contains("• Ύψος: 1,05 m"))
        assertTrue(dayCompact.contains("+50 cm από 10/12 • +53 cm από γέννηση"))
        val dayCardModel = DaySummaryCardRenderer.buildDaySummaryCardModel(dayInput)
        assertTrue(dayCardModel.hasHeight)
        assertEquals("1,05 m", dayCardModel.heightValue)
        assertEquals("Πραγματική μέτρηση", dayCardModel.heightStatusBadge)

        // Month summary via buildCalendarUiState
        val calendarState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = d15,
            records = listOf(r1, r10, r15),
            priorWeight = null,
            babyProfile = BabyProfile(name = "Μαρία", gender = BabyGender.GIRL, birthDate = d1),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
            birthActualHeight = birthHeight,
        )
        assertEquals(1050, calendarState.latestDisplayHeight?.heightMm)
        assertEquals("Τελευταία μέτρηση ύψους (15/12/2026)", calendarState.latestHeightSubtitle)
        assertTrue(calendarState.periodShareSummaryText.contains("• Ύψος: 1,05 m — πραγματική μέτρηση (15/12/2026)"))

        // Selected dates summary
        val selectedSummary = BuildSelectedDatesSummaryUseCase()(
            selectedDates = setOf(d10, d15),
            records = listOf(r1, r10, r15),
            priorActualWeightBeforeRange = null,
            birthDate = d1,
            birthActualHeight = birthHeight,
        )!!
        assertEquals(1050, selectedSummary.latestHeight?.heightMm)
        assertEquals(500, selectedSummary.latestHeightDelta?.deltaFromPreviousMm)
        val selectedText = SummaryShareFormatter.formatSelectedDatesSummary(
            SelectedDatesShareSummaryInput(babyName = "Μαρία", babyGender = BabyGender.GIRL, summary = selectedSummary),
        )
        assertTrue(selectedText.contains("• Ύψος: 1,05 m — πραγματική μέτρηση (15/12/2026)"))

        // Period summary with carried-forward height < 100 cm
        val periodCarriedText = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = null,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 1,
                totalFeedings = 4,
                totalSupplementMl = 0,
                totalUrineCount = 4,
                totalStoolCount = 1,
                latestWeight = null,
                latestWeightDelta = null,
                latestHeight = HeightDisplay(520, isActual = false, measuredOnDate = d1),
                latestHeightDelta = null,
            ),
        )
        assertTrue(periodCarriedText.contains("• Ύψος: 52 cm — από προηγούμενη μέτρηση (01/12/2026)"))
    }

    @Test
    fun `time series, chart ticks, share card, and historical alerts support height`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d5 = LocalDate.of(2026, 12, 5)
        val d10 = LocalDate.of(2026, 12, 10)
        val records = listOf(
            DayRecord(date = d1, heightMm = 520, isActualHeightMeasurement = true),
            DayRecord(date = d5, heightMm = 600, isActualHeightMeasurement = false),
            DayRecord(date = d10, heightMm = 1050, isActualHeightMeasurement = true),
        )

        val series = BuildTimeSeriesUseCase()(TimeSeriesMetric.HEIGHT, d1, d10, records, null)
        assertEquals(listOf(d1, d10), series.map { it.date })
        assertEquals(listOf(520f, 1050f), series.map { it.value })
        assertTrue(series.all { !it.isCarriedForward })

        val (minY, maxY) = computeYBounds(TimeSeriesMetric.HEIGHT, listOf(520f, 680f))
        assertTrue(minY <= 520f && maxY >= 680f)
        assertEquals(0f, minY % 10f)
        assertEquals(0f, ((maxY - minY) / 4f) % 10f)

        assertEquals("52 cm", formatYAxisTick(TimeSeriesMetric.HEIGHT, 520f))
        assertEquals("1,00 m", formatYAxisTick(TimeSeriesMetric.HEIGHT, 1000f))
        assertEquals("1,05 m", formatYAxisTick(TimeSeriesMetric.HEIGHT, 1050f))
        assertEquals("52 cm", formatPointValue(TimeSeriesMetric.HEIGHT, 520f))
        assertEquals("1,05 m", formatStatValue(TimeSeriesMetric.HEIGHT, 1050f))
        assertEquals("height", DaySummaryShareManager.chartMetricFileSlug(TimeSeriesMetric.HEIGHT))

        val cardModel = ChartShareCardRenderer.buildChartShareCardModel(
            ChartShareInput(
                metric = TimeSeriesMetric.HEIGHT,
                range = TimeSeriesRange.DAYS_14,
                referenceMonth = YearMonth.of(2026, 12),
                startDate = d1,
                endDate = d10,
                points = series,
                summaryStats = MetricSummaryStats(minValue = 520f, maxValue = 1050f, averageValue = 785f, actualMeasurementsCount = 2),
            ),
        )
        assertEquals("Ύψος (μήκος)", cardModel.title)
        assertEquals("52 cm", cardModel.minLabel)
        assertEquals("1,05 m", cardModel.maxLabel)

        val detector = DetectHistoricalRecordsUseCase()
        val alerts = detector.detect(
            candidateRecord = DayRecord(date = d10.plusDays(1), heightMm = 1080, isActualHeightMeasurement = true),
            allHistoricalRecords = listOf(
                DayRecord(date = d1, heightMm = 520, isActualHeightMeasurement = true),
                DayRecord(date = d5, heightMm = 550, isActualHeightMeasurement = true),
            ),
        )
        val heightAlert = alerts.single { it.metric == TimeSeriesMetric.HEIGHT }
        assertEquals(RecordExtremumType.NEW_MAX, heightAlert.type)
        assertEquals("Νέο ιστορικό μέγιστο: Ύψος 1,08 m", detector.formatAlertLine(heightAlert))
    }

    @Test
    fun `SpreadsheetExportFormatter round-trips height in xlsx and csv, accepts legacy sheets, and rejects out-of-range height`() {
        val codec = SpreadsheetExportFormatter(ResolveWeightCarryForwardUseCase(), DayOneValidator(fixedClock))
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 11)
        val records = listOf(
            DayRecord(date = d1, heightMm = 525, isActualHeightMeasurement = true),
            DayRecord(date = d2, urineCount = 3), // height carried forward, actual = Όχι
        )

        val xlsxParsed = codec.parse(codec.exportToXlsx(records)) as SpreadsheetParseResult.Success
        assertEquals(SpreadsheetFileFormat.XLSX, xlsxParsed.data.format)
        assertEquals(1, xlsxParsed.data.actualHeightsCount)
        assertEquals(525, xlsxParsed.data.records[0].heightMm)
        assertTrue(xlsxParsed.data.records[0].isActualHeightMeasurement)
        assertNull(xlsxParsed.data.records[1].heightMm)
        assertFalse(xlsxParsed.data.records[1].isActualHeightMeasurement)

        val csvParsed = codec.parse(codec.exportToCsv(records)) as SpreadsheetParseResult.Success
        assertEquals(SpreadsheetFileFormat.CSV, csvParsed.data.format)
        assertEquals(1, csvParsed.data.actualHeightsCount)
        assertEquals(525, csvParsed.data.records[0].heightMm)

        // Legacy CSV without height columns remains valid
        val legacyCsv = """
            [${SpreadsheetSchema.SHEET_DAILY_SUMMARY}]
            ${SpreadsheetSchema.REQUIRED_DAILY_SUMMARY_HEADERS.joinToString(",")}
            2026-12-10,Ναι,1,0,3,1,3400,Ναι

            [${SpreadsheetSchema.SHEET_FEEDING_SLOTS}]
            ${SpreadsheetSchema.FEEDING_SLOTS_HEADERS.joinToString(",")}
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val legacyParsed = codec.parse(legacyCsv)
        assertTrue(legacyParsed is SpreadsheetParseResult.Success)
        assertNull((legacyParsed as SpreadsheetParseResult.Success).data.records.single().heightMm)

        // Out-of-range height rejected
        val invalidHeightCsv = """
            [${SpreadsheetSchema.SHEET_DAILY_SUMMARY}]
            ${SpreadsheetSchema.DAILY_SUMMARY_HEADERS.joinToString(",")}
            2026-12-10,Ναι,0,0,3,1,3400,Ναι,,250,Ναι

            [${SpreadsheetSchema.SHEET_FEEDING_SLOTS}]
            ${SpreadsheetSchema.FEEDING_SLOTS_HEADERS.joinToString(",")}
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val invalidParsed = codec.parse(invalidHeightCsv)
        assertTrue(invalidParsed is SpreadsheetParseResult.Error)
    }

    @Test
    fun `calendar cell display content formats actual height below 100cm as cm and at or above 100cm as meters and omits missing or carried-forward height`() {
        val day9 = LocalDate.of(2026, 12, 9)
        val day10 = LocalDate.of(2026, 12, 10)
        val day11 = LocalDate.of(2026, 12, 11)
        val day12 = LocalDate.of(2026, 12, 12)
        val day13 = LocalDate.of(2026, 12, 13)

        val state = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = day13,
            records = listOf(
                DayRecord(
                    date = day10,
                    heightMm = 520,
                    isActualHeightMeasurement = true,
                ),
                DayRecord(
                    date = day11,
                    urineCount = 3,
                ),
                DayRecord(
                    date = day12,
                    heightMm = 995,
                    isActualHeightMeasurement = true,
                ),
                DayRecord(
                    date = day13,
                    weightGrams = 3450f,
                    isActualWeightMeasurement = true,
                    heightMm = 1050,
                    isActualHeightMeasurement = true,
                    feedingSlots = listOf(
                        FeedingSlot(1L, day13, 60, FeedingType.MIXED, amountMl = 60),
                    ),
                ),
            ),
            priorWeight = null,
            babyProfile = BabyProfile(
                name = "Νίκος",
                gender = BabyGender.BOY,
                birthDate = day10,
                isOnboardingCompleted = true,
            ),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
            resolveHeightCarryForward = ResolveHeightCarryForwardUseCase(),
        )

        val cell9 = state.cells.single { it.date == day9 }.displayContent
        assertNull(cell9.heightLabel)
        assertNull(cell9.styledHeight)
        assertEquals(0, cell9.visibleIndicatorCount)
        assertFalse(cell9.accessibilityDescription.orEmpty().contains("Ύψος:"))

        val cell10 = state.cells.single { it.date == day10 }.displayContent
        assertEquals("52 cm", cell10.heightLabel)
        assertEquals("52 cm", cell10.styledHeight?.text)
        assertEquals(1, cell10.visibleIndicatorCount)
        assertTrue(cell10.accessibilityDescription.orEmpty().contains("Ύψος: 52 cm"))

        // Carried-forward height on day 11 must NOT render inside the calendar cell
        val cell11Summary = state.cells.single { it.date == day11 }.summary!!
        assertEquals(520, cell11Summary.heightDisplay?.heightMm)
        assertFalse(cell11Summary.heightDisplay?.isActual == true)
        val cell11 = state.cells.single { it.date == day11 }.displayContent
        assertNull(cell11.heightLabel)
        assertNull(cell11.styledHeight)
        assertEquals(0, cell11.visibleIndicatorCount)
        assertFalse(cell11.accessibilityDescription.orEmpty().contains("Ύψος:"))

        // Rounding promotion boundary: 995 mm -> 1,00 m
        val cell12 = state.cells.single { it.date == day12 }.displayContent
        assertEquals("1,00 m", cell12.heightLabel)
        assertEquals("1,00 m", cell12.styledHeight?.text)

        // All 6 indicators present together
        val cell13 = state.cells.single { it.date == day13 }.displayContent
        assertEquals("1,05 m", cell13.heightLabel)
        assertEquals("3,45kg", cell13.weightLabel)
        assertEquals(6, cell13.visibleIndicatorCount)
        assertTrue(cell13.accessibilityDescription.orEmpty().contains("Ύψος: 1,05 m"))
    }

    @Test
    fun `buildCalendarUiState invalidates cached calendar cell when height is added updated or cleared`() {
        val month = YearMonth.of(2026, 12)
        val day14 = LocalDate.of(2026, 12, 14)
        val resolveWeight = ResolveWeightCarryForwardUseCase()
        val resolveHeight = ResolveHeightCarryForwardUseCase()

        val initialState = buildCalendarUiState(
            month = month,
            today = day14,
            records = listOf(DayRecord(date = day14, urineCount = 2)),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
            resolveHeightCarryForward = resolveHeight,
        )
        val initialCell = initialState.cells.single { it.date == day14 }
        assertNull(initialCell.displayContent.heightLabel)

        val addedState = buildCalendarUiState(
            month = month,
            today = day14,
            records = listOf(
                DayRecord(
                    date = day14,
                    urineCount = 2,
                    heightMm = 540,
                    isActualHeightMeasurement = true,
                ),
            ),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
            previousState = initialState,
            resolveHeightCarryForward = resolveHeight,
        )
        val addedCell = addedState.cells.single { it.date == day14 }
        assertNotSame(initialCell, addedCell)
        assertEquals("54 cm", addedCell.displayContent.heightLabel)

        val updatedState = buildCalendarUiState(
            month = month,
            today = day14,
            records = listOf(
                DayRecord(
                    date = day14,
                    urineCount = 2,
                    heightMm = 1010,
                    isActualHeightMeasurement = true,
                ),
            ),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
            previousState = addedState,
            resolveHeightCarryForward = resolveHeight,
        )
        val updatedCell = updatedState.cells.single { it.date == day14 }
        assertNotSame(addedCell, updatedCell)
        assertEquals("1,01 m", updatedCell.displayContent.heightLabel)

        val clearedState = buildCalendarUiState(
            month = month,
            today = day14,
            records = listOf(DayRecord(date = day14, urineCount = 2)),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = resolveWeight,
            previousState = updatedState,
            resolveHeightCarryForward = resolveHeight,
        )
        val clearedCell = clearedState.cells.single { it.date == day14 }
        assertNotSame(updatedCell, clearedCell)
        assertNull(clearedCell.displayContent.heightLabel)
    }
}
