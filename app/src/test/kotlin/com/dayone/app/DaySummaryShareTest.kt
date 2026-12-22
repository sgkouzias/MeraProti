package com.dayone.app

import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.FeedingBreakdownFormatter
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SelectedDatesShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.formatter.SummarySharePrivacyOptions
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.SelectedDatesSummary
import com.dayone.app.domain.model.SummaryNoteEntry
import com.dayone.app.domain.model.TimeSeriesMetric
import com.dayone.app.domain.model.TimeSeriesPoint
import com.dayone.app.domain.model.TimeSeriesRange
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.ui.calendar.CalendarUiState
import com.dayone.app.ui.dayentry.DayEntryUiState
import com.dayone.app.ui.share.ChartShareCardRenderer
import com.dayone.app.ui.share.ChartShareInput
import com.dayone.app.ui.share.DaySummaryCardRenderer
import com.dayone.app.ui.share.DaySummaryShareManager
import com.dayone.app.ui.share.LogoBounds
import com.dayone.app.ui.share.SharePngCategory
import com.dayone.app.ui.share.SummaryCardLogoLoader
import com.dayone.app.ui.share.SummarySharePayload
import com.dayone.app.ui.timeseries.MetricSummaryStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

class DaySummaryShareTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `formatDaySummaryCompactChat outputs clean bubble-friendly text without dividers`() {
        val date = LocalDate.of(2026, 12, 16)
        val text = SummaryShareFormatter.formatDaySummaryCompactChat(
            DayShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                date = date,
                feedingCount = 8,
                hasBreastMilk = true,
                totalSupplementMl = 310,
                urineCount = 6,
                stoolCount = 3,
                weightDisplay = WeightDisplay(
                    grams = 3450f,
                    isActual = true,
                    measuredOnDate = date,
                ),
                weightDelta = WeightDeltaSummary(
                    currentWeightGrams = 3450f,
                    currentDate = date,
                    previousActualWeightGrams = 3320f,
                    previousActualDate = LocalDate.of(2026, 12, 13),
                    deltaFromPreviousGrams = 130,
                    birthWeightGrams = 3200f,
                    birthDate = LocalDate.of(2026, 12, 1),
                    deltaFromBirthGrams = 250,
                ),
                notes = listOf(
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 14 * 60 + 30, note = "  Ύπνος\nμετά "),
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 8 * 60, note = "Ήρεμο τάισμα"),
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 10 * 60, note = "   "),
                ),
            ),
        )

        assertFalse(text.contains("────"))
        assertFalse(text.contains("─"))
        assertFalse(text.contains("*"))

        val expected = listOf(
            "☀️ Σύνοψη ημέρας Μαρίας",
            "16/12/2026",
            "",
            "• Θηλασμοί: 8",
            "• Συμπλήρωμα: 310 ml (38,8 ml/θηλ.)",
            "• Πάνες: Ούρηση 6 • Κένωση 3",
            "• Βάρος: 3.450 g (3,45 kg)",
            "  +130 g από 13/12 • +250 g από γέννηση",
            "",
            "Σημειώσεις:",
            "• 08:00 — Ήρεμο τάισμα",
            "• 14:30 — Ύπνος μετά",
        ).joinToString("\n")
        assertEquals(expected, text)
    }

    @Test
    fun `formatDaySummaryCompactChat hides missing and zero fields cleanly`() {
        val date = LocalDate.of(2026, 12, 16)

        val partial = SummaryShareFormatter.formatDaySummaryCompactChat(
            DayShareSummaryInput(
                babyName = "   ",
                date = date,
                feedingCount = 0,
                hasBreastMilk = false,
                totalSupplementMl = 0,
                urineCount = 4,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
                notes = listOf(SummaryNoteEntry(date = date, timeMinutesOfDay = 9 * 60, note = "  \n ")),
            ),
        )
        assertEquals(
            listOf(
                "☀️ Σύνοψη ημέρας",
                "16/12/2026",
                "",
                "• Πάνες: Ούρηση 4",
            ).joinToString("\n"),
            partial,
        )
        assertFalse(partial.contains("Θηλασμοί"))
        assertFalse(partial.contains("Συμπλήρωμα"))
        assertFalse(partial.contains("Κένωση"))
        assertFalse(partial.contains("Βάρος"))
        assertFalse(partial.contains("Δεν έχει καταχωρηθεί"))
        assertFalse(partial.contains("Σημειώσεις:"))

        val stoolOnly = SummaryShareFormatter.formatDaySummaryCompactChat(
            DayShareSummaryInput(
                babyName = "Νίκος",
                babyGender = BabyGender.BOY,
                date = date,
                feedingCount = 0,
                hasBreastMilk = false,
                totalSupplementMl = 60,
                urineCount = 0,
                stoolCount = 2,
                weightDisplay = WeightDisplay(
                    grams = 3320f,
                    isActual = false,
                    measuredOnDate = LocalDate.of(2026, 12, 13),
                ),
                weightDelta = null,
            ),
        )
        assertEquals(
            listOf(
                "☀️ Σύνοψη ημέρας Νίκου",
                "16/12/2026",
                "",
                "• Συμπλήρωμα: 60 ml",
                "• Πάνες: Κένωση 2",
                "• Βάρος: 3.320 g (από 13/12)",
            ).joinToString("\n"),
            stoolOnly,
        )
        assertFalse(stoolOnly.contains("ml/θηλ."))

        val crossYearCarryForward = SummaryShareFormatter.formatDaySummaryCompactChat(
            DayShareSummaryInput(
                babyName = null,
                date = LocalDate.of(2027, 1, 2),
                feedingCount = 5,
                hasBreastMilk = false,
                totalSupplementMl = 0,
                urineCount = 0,
                stoolCount = 0,
                weightDisplay = WeightDisplay(
                    grams = 3400f,
                    isActual = false,
                    measuredOnDate = LocalDate.of(2026, 12, 30),
                ),
                weightDelta = null,
            ),
        )
        assertTrue(crossYearCarryForward.contains("• Θηλασμοί: 5"))
        assertFalse(crossYearCarryForward.contains("(μητρικό)"))
        assertTrue(crossYearCarryForward.contains("• Βάρος: 3.400 g (από 30/12/2026)"))

        val emptyDay = SummaryShareFormatter.formatDaySummaryCompactChat(
            DayShareSummaryInput(
                babyName = null,
                date = date,
                feedingCount = 0,
                hasBreastMilk = false,
                totalSupplementMl = 0,
                urineCount = 0,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
            ),
        )
        assertEquals(
            listOf(
                "☀️ Σύνοψη ημέρας",
                "16/12/2026",
                "",
                "• Χωρίς καταγραφές για την ημέρα",
            ).joinToString("\n"),
            emptyDay,
        )
    }

    @Test
    fun `DayEntryUiState compactChatShareSummaryText matches formatter output`() {
        val date = LocalDate.of(2026, 12, 18)
        val state = DayEntryUiState(
            date = date,
            babyName = "Ιωάννα",
            babyGender = BabyGender.GIRL,
            feedingSlots = listOf(
                FeedingSlot(
                    id = 1L,
                    dayDate = date,
                    timeMinutesOfDay = 7 * 60 + 15,
                    feedingType = FeedingType.MIXED,
                    amountMl = 45,
                    note = "Πρωινό",
                ),
            ),
            urineCount = 3,
            stoolCount = 1,
        )

        val expected = SummaryShareFormatter.formatDaySummaryCompactChat(state.dayShareSummaryInput)
        assertEquals(expected, state.compactChatShareSummaryText)
        assertFalse(state.compactChatShareSummaryText.contains("────"))
    }

    @Test
    fun `SummaryCardLogoLoader computes subtle logo spec and handles fallback candidates safely`() {
        val spec1080 = SummaryCardLogoLoader.computeSubtleLogoSpec(1080)
        assertTrue("Expected sizePx in 65..86 (6%-8% of 1080), got ${spec1080.sizePx}", spec1080.sizePx in 65..86)
        assertTrue("Expected alpha in 216..235 (0.85-0.92), got ${spec1080.alpha}", spec1080.alpha in 216..235)
        assertTrue(spec1080.badgePaddingPx >= 4)

        val spec540 = SummaryCardLogoLoader.computeSubtleLogoSpec(540)
        assertTrue("Expected sizePx in 32..40 for 540px card, got ${spec540.sizePx}", spec540.sizePx in 32..40)

        val candidates = SummaryCardLogoLoader.resolveLogoResourceCandidates(
            primaryResId = 10,
            fallbackResIds = listOf(0, -1, 10, 20, 30, 20),
        )
        assertEquals(listOf(10, 20, 30), candidates)

        val loaded = SummaryCardLogoLoader.loadFirstAvailableLogo(candidates) { resId ->
            when (resId) {
                10 -> error("Simulated adaptive icon decode failure")
                20 -> null
                30 -> "fallback-logo"
                else -> null
            }
        }
        assertEquals("fallback-logo", loaded)

        val allFailed = SummaryCardLogoLoader.loadFirstAvailableLogo(listOf(1, 2)) {
            error("Always fails")
        }
        assertNull(allFailed)
    }

    @Test
    fun `SummaryCardLogoLoader computes aspect-fit bounds including unsized drawables`() {
        assertEquals(
            LogoBounds(0, 0, 64, 64),
            SummaryCardLogoLoader.computeAspectFitBounds(-1, -1, 64),
        )
        assertEquals(
            LogoBounds(0, 0, 64, 64),
            SummaryCardLogoLoader.computeAspectFitBounds(0, 100, 64),
        )
        assertEquals(
            LogoBounds(0, 0, 64, 64),
            SummaryCardLogoLoader.computeAspectFitBounds(512, 512, 64),
        )
        assertEquals(
            LogoBounds(0, 16, 64, 48),
            SummaryCardLogoLoader.computeAspectFitBounds(200, 100, 64),
        )
        assertEquals(
            LogoBounds(16, 0, 48, 64),
            SummaryCardLogoLoader.computeAspectFitBounds(100, 200, 64),
        )
    }

    @Test
    fun `buildDaySummaryCardModel maps Greek fields and filters blank notes`() {
        val date = LocalDate.of(2026, 12, 16)
        val model = DaySummaryCardRenderer.buildDaySummaryCardModel(
            DayShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                date = date,
                feedingCount = 7,
                hasBreastMilk = true,
                totalSupplementMl = 210,
                urineCount = 5,
                stoolCount = 2,
                weightDisplay = WeightDisplay(
                    grams = 3450f,
                    isActual = true,
                    measuredOnDate = date,
                ),
                weightDelta = WeightDeltaSummary(
                    currentWeightGrams = 3450f,
                    currentDate = date,
                    previousActualWeightGrams = 3350f,
                    previousActualDate = LocalDate.of(2026, 12, 14),
                    deltaFromPreviousGrams = 100,
                ),
                notes = listOf(
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 15 * 60, note = "Δεύτερη"),
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 8 * 60, note = "  "),
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 9 * 60 + 5, note = "Πρώτη"),
                ),
            ),
        )

        assertEquals("Μέρα Πρώτη", model.brandTitle)
        assertEquals("16/12/2026", model.numericDateLabel)
        assertEquals("16 Δεκεμβρίου 2026", model.fullDateLabel)
        assertEquals("Σύνοψη ημέρας Μαρίας", model.headerTitle)
        assertEquals("7", model.feedingsValue)
        assertNull(model.feedingsSubtitle)
        assertEquals("210 ml", model.supplementValue)
        assertEquals("30 ml/θηλ.", model.supplementSubtitle)
        assertEquals("5", model.urineValue)
        assertEquals("2", model.stoolValue)
        assertEquals("3.450 g (3,45 kg)", model.weightValue)
        assertEquals("Πραγματική ζύγιση", model.weightStatusBadge)
        assertEquals("+100 g από 14/12", model.weightDeltaLabel)
        assertTrue(model.hasWeight)
        assertEquals(listOf("• 09:05 — Πρώτη", "• 15:00 — Δεύτερη"), model.notes)
        assertEquals(0, model.overflowNotesCount)
    }

    @Test
    fun `DaySummaryShareManager formats unique timestamped filenames and cleans categories separately`() {
        val dec16 = LocalDate.of(2026, 12, 16)
        val ts = 1_765_886_400_123L // 2025-12-16T12:00:00.123Z
        val expectedSuffix = "20251216_120000_123_abc12345.png"
        assertEquals(
            "summary_day_2026-12-16_$expectedSuffix",
            DaySummaryShareManager.shareFileNameForDate(dec16, nowEpochMs = ts, nonce = "abc12345"),
        )
        assertEquals(
            "summary_day_2026-12-16_$expectedSuffix",
            DaySummaryShareManager.shareFileNameFor(
                SummarySharePayload.Day(
                    DayShareSummaryInput(
                        babyName = null,
                        date = dec16,
                        feedingCount = 0,
                        hasBreastMilk = false,
                        totalSupplementMl = 0,
                        urineCount = 0,
                        stoolCount = 0,
                        weightDisplay = null,
                        weightDelta = null,
                    ),
                ),
                nowEpochMs = ts,
                nonce = "abc12345",
            ),
        )
        assertEquals(
            "summary_month_2026-12_$expectedSuffix",
            DaySummaryShareManager.shareFileNameFor(
                SummarySharePayload.Month(
                    input = PeriodShareSummaryInput(
                        babyName = null,
                        periodLabel = "Δεκέμβριος 2026",
                        loggedDaysCount = 0,
                        totalFeedings = 0,
                        totalSupplementMl = 0,
                        totalUrineCount = 0,
                        totalStoolCount = 0,
                        latestWeight = null,
                        latestWeightDelta = null,
                    ),
                    yearMonth = YearMonth.of(2026, 12),
                ),
                nowEpochMs = ts,
                nonce = "abc12345",
            ),
        )
        val multiSelectedInput = SelectedDatesShareSummaryInput(
            babyName = null,
            summary = SelectedDatesSummary(
                selectedDates = listOf(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 10)),
                loggedDaysCount = 2,
                totalFeedings = 10,
                totalSupplementMl = 100,
                totalUrineCount = 8,
                totalStoolCount = 3,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals(
            "summary_selected_2026-12-10_to_2026-12-14_$expectedSuffix",
            DaySummaryShareManager.shareFileNameFor(
                SummarySharePayload.SelectedDates(multiSelectedInput),
                nowEpochMs = ts,
                nonce = "abc12345",
            ),
        )
        assertEquals(
            "summary_selected_2026-12-16_$expectedSuffix",
            DaySummaryShareManager.shareFileNameFor(
                SummarySharePayload.SelectedDates(
                    multiSelectedInput.copy(
                        summary = multiSelectedInput.summary.copy(selectedDates = listOf(dec16)),
                    ),
                ),
                nowEpochMs = ts,
                nonce = "abc12345",
            ),
        )
        assertEquals(
            "summary_selected_$expectedSuffix",
            DaySummaryShareManager.shareFileNameFor(
                SummarySharePayload.SelectedDates(
                    multiSelectedInput.copy(
                        summary = multiSelectedInput.summary.copy(selectedDates = emptyList()),
                    ),
                ),
                nowEpochMs = ts,
                nonce = "abc12345",
            ),
        )

        // Rapid consecutive calls generate distinct filenames
        val n1 = DaySummaryShareManager.shareFileNameForDate(dec16, nowEpochMs = ts)
        val n2 = DaySummaryShareManager.shareFileNameForDate(dec16, nowEpochMs = ts)
        assertTrue(n1 != n2)

        val shareDir = tempFolder.newFolder("share")
        val now = 200_000_000L
        val oldSummary = File(shareDir, "summary_day_2026-12-14_old.png").apply {
            writeText("old1")
            setLastModified(now - DaySummaryShareManager.MAX_SHARE_PNG_AGE_MS - 5_000L)
        }
        val recentSummary = File(shareDir, "summary_day_2026-12-16_new.png").apply {
            writeText("recent")
            setLastModified(now - 5_000L)
        }
        val oldChart = File(shareDir, "chart_weight_2026-12-14_old.png").apply {
            writeText("chart")
            setLastModified(now - DaySummaryShareManager.MAX_SHARE_PNG_AGE_MS - 5_000L)
        }
        val keepTxt = File(shareDir, "notes.txt").apply { writeText("keep") }
        val subDir = File(shareDir, "nested").apply { mkdirs() }
        val nestedPng = File(subDir, "summary_nested.png").apply { writeText("keep-nested") }

        val deletedSummary = DaySummaryShareManager.cleanOldSharePngs(
            shareDir = shareDir,
            category = SharePngCategory.SUMMARY,
            nowEpochMs = now,
        )
        assertEquals(1, deletedSummary)
        assertFalse(oldSummary.exists())
        assertTrue(recentSummary.exists())
        assertTrue("Chart PNG must not be touched by SUMMARY cleanup", oldChart.exists())
        assertTrue(keepTxt.exists())
        assertTrue(nestedPng.exists())

        val deletedChart = DaySummaryShareManager.cleanOldSharePngs(
            shareDir = shareDir,
            category = SharePngCategory.CHART,
            nowEpochMs = now,
        )
        assertEquals(1, deletedChart)
        assertFalse(oldChart.exists())
        assertTrue(recentSummary.exists())
    }

    @Test
    fun `formatPeriodSummaryCompactChat formats full empty and cross-year months without dividers`() {
        val fullInput = PeriodShareSummaryInput(
            babyName = "Μαρία",
            babyGender = BabyGender.GIRL,
            periodLabel = "Δεκέμβριος 2026",
            loggedDaysCount = 10,
            totalFeedings = 60,
            totalSupplementMl = 1500,
            totalUrineCount = 48,
            totalStoolCount = 18,
            latestWeight = WeightDisplay(
                grams = 3520f,
                isActual = true,
                measuredOnDate = LocalDate.of(2026, 12, 16),
            ),
            latestWeightDelta = WeightDeltaSummary(
                currentWeightGrams = 3520f,
                currentDate = LocalDate.of(2026, 12, 16),
                previousActualWeightGrams = 3400f,
                previousActualDate = LocalDate.of(2026, 12, 12),
                deltaFromPreviousGrams = 120,
            ),
            notes = listOf(
                SummaryNoteEntry(LocalDate.of(2026, 12, 16), 18 * 60 + 5, "Βραδινό"),
                SummaryNoteEntry(LocalDate.of(2026, 12, 5), 8 * 60, "  Πρωινό "),
                SummaryNoteEntry(LocalDate.of(2026, 12, 7), 12 * 60, "   "),
            ),
        )
        val fullText = SummaryShareFormatter.formatPeriodSummaryCompactChat(fullInput)
        assertFalse(fullText.contains("────"))
        assertFalse(fullText.contains("─"))
        assertFalse(fullText.contains("*"))
        assertEquals(
            listOf(
                "☀️ Σύνοψη μήνα Μαρίας",
                "Δεκέμβριος 2026 (10 ημέρες)",
                "",
                "• Θηλασμοί: 60",
                "• Συμπλήρωμα: 1500 ml (25 ml/θηλ.)",
                "• Πάνες: Ούρηση 48 • Κένωση 18",
                "• Βάρος: 3.520 g (3,52 kg) (16/12)",
                "  +120 g από 12/12",
                "",
                "Σημειώσεις:",
                "• 05/12 08:00 — Πρωινό",
                "• 16/12 18:05 — Βραδινό",
            ).joinToString("\n"),
            fullText,
        )

        val emptyMonth = SummaryShareFormatter.formatPeriodSummaryCompactChat(
            PeriodShareSummaryInput(
                babyName = "  ",
                periodLabel = "Ιανουάριος 2027",
                loggedDaysCount = 0,
                totalFeedings = 0,
                totalSupplementMl = 0,
                totalUrineCount = 0,
                totalStoolCount = 0,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals(
            listOf(
                "☀️ Σύνοψη μήνα",
                "Ιανουάριος 2027",
                "",
                "• Χωρίς καταγραφές για τον μήνα",
            ).joinToString("\n"),
            emptyMonth,
        )

        val crossYearCarry = SummaryShareFormatter.formatPeriodSummaryCompactChat(
            PeriodShareSummaryInput(
                babyName = null,
                periodLabel = "Ιανουάριος 2027",
                loggedDaysCount = 1,
                totalFeedings = 0,
                totalSupplementMl = 50,
                totalUrineCount = 2,
                totalStoolCount = 0,
                latestWeight = WeightDisplay(
                    grams = 3300f,
                    isActual = false,
                    measuredOnDate = LocalDate.of(2026, 12, 29),
                ),
                latestWeightDelta = null,
                notes = listOf(
                    SummaryNoteEntry(LocalDate.of(2026, 12, 31), 23 * 60, "Τέλος έτους"),
                    SummaryNoteEntry(LocalDate.of(2027, 1, 1), 6 * 60, "Πρωτοχρονιά"),
                ),
            ),
        )
        assertTrue(crossYearCarry.contains("Ιανουάριος 2027 (1 ημέρα)"))
        assertTrue(crossYearCarry.contains("• Συμπλήρωμα: 50 ml"))
        assertFalse(crossYearCarry.contains("ml/θηλ."))
        assertTrue(crossYearCarry.contains("• Πάνες: Ούρηση 2"))
        assertFalse(crossYearCarry.contains("Κένωση"))
        assertTrue(crossYearCarry.contains("• Βάρος: 3.300 g (από 29/12/2026)"))
        assertTrue(crossYearCarry.contains("• 31/12/2026 23:00 — Τέλος έτους"))
        assertTrue(crossYearCarry.contains("• 01/01/2027 06:00 — Πρωτοχρονιά"))

        val uiState = CalendarUiState(
            displayedMonth = YearMonth.of(2026, 12),
            babyProfile = BabyProfile(name = "Μαρία", gender = BabyGender.GIRL),
            monthYearLabel = "Δεκέμβριος 2026",
            loggedDaysCount = 10,
            monthTotalFeedings = 60,
            monthTotalSupplementMl = 1500,
            monthTotalUrine = 48,
            monthTotalStool = 18,
            latestDisplayWeight = fullInput.latestWeight,
            latestWeightDelta = fullInput.latestWeightDelta,
            monthNotes = fullInput.notes,
        )
        assertEquals(fullText, uiState.periodCompactChatShareSummaryText)
    }

    @Test
    fun `formatSelectedDatesSummaryCompactChat handles contiguous partial empty and cross-year selections`() {
        val dec10 = LocalDate.of(2026, 12, 10)
        val dec11 = LocalDate.of(2026, 12, 11)
        val dec12 = LocalDate.of(2026, 12, 12)
        val contiguous = SelectedDatesShareSummaryInput(
            babyName = "Νίκος",
            babyGender = BabyGender.BOY,
            summary = SelectedDatesSummary(
                selectedDates = listOf(dec10, dec11, dec12),
                loggedDaysCount = 3,
                totalFeedings = 20,
                totalSupplementMl = 360,
                totalUrineCount = 18,
                totalStoolCount = 7,
                latestWeight = WeightDisplay(3450f, isActual = true, measuredOnDate = dec12),
                latestWeightDelta = WeightDeltaSummary(
                    currentWeightGrams = 3450f,
                    currentDate = dec12,
                    previousActualWeightGrams = 3350f,
                    previousActualDate = dec10,
                    deltaFromPreviousGrams = 100,
                ),
            ),
        )
        val contiguousText = SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(contiguous)
        assertFalse(contiguousText.contains("────"))
        assertFalse(contiguousText.contains("─"))
        assertFalse(contiguousText.contains("*"))
        assertEquals(
            listOf(
                "☀️ Σύνοψη επιλεγμένων Νίκου",
                "10/12 – 12/12/2026",
                "3 ημέρες",
                "",
                "• Θηλασμοί: 20",
                "• Συμπλήρωμα: 360 ml (18 ml/θηλ.)",
                "• Πάνες: Ούρηση 18 • Κένωση 7",
                "• Βάρος: 3.450 g (3,45 kg) (12/12)",
                "  +100 g από 10/12",
            ).joinToString("\n"),
            contiguousText,
        )

        val partialCrossYear = SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(
            SelectedDatesShareSummaryInput(
                babyName = null,
                summary = SelectedDatesSummary(
                    selectedDates = listOf(LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 2)),
                    loggedDaysCount = 1,
                    totalFeedings = 0,
                    totalSupplementMl = 0,
                    totalUrineCount = 0,
                    totalStoolCount = 0,
                    latestWeight = null,
                    latestWeightDelta = null,
                ),
            ),
        )
        assertEquals(
            listOf(
                "☀️ Σύνοψη επιλεγμένων",
                "30/12/2026, 02/01/2027",
                "2 ημέρες • 1 με καταγραφή",
                "",
                "• Χωρίς καταγραφές για τις επιλεγμένες ημέρες",
            ).joinToString("\n"),
            partialCrossYear,
        )

        val zeroLoggedSingle = SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(
            SelectedDatesShareSummaryInput(
                babyName = null,
                summary = SelectedDatesSummary(
                    selectedDates = listOf(dec10),
                    loggedDaysCount = 0,
                    totalFeedings = 0,
                    totalSupplementMl = 0,
                    totalUrineCount = 0,
                    totalStoolCount = 0,
                    latestWeight = null,
                    latestWeightDelta = null,
                ),
            ),
        )
        assertTrue(zeroLoggedSingle.contains("10/12/2026\n1 ημέρα • χωρίς καταγραφές"))

        val emptySelection = SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(
            SelectedDatesShareSummaryInput(
                babyName = null,
                summary = SelectedDatesSummary(
                    selectedDates = emptyList(),
                    loggedDaysCount = 0,
                    totalFeedings = 0,
                    totalSupplementMl = 0,
                    totalUrineCount = 0,
                    totalStoolCount = 0,
                    latestWeight = null,
                    latestWeightDelta = null,
                ),
            ),
        )
        assertTrue(emptySelection.contains("• Χωρίς καταγραφές για τις επιλεγμένες ημέρες"))

        val uiState = CalendarUiState(
            babyProfile = BabyProfile(name = "Νίκος", gender = BabyGender.BOY),
            selectedDates = setOf(dec10, dec11, dec12),
            selectedDatesSummary = contiguous.summary,
        )
        assertEquals(contiguousText, uiState.selectedDatesCompactChatShareSummaryText)
    }

    @Test
    fun `buildPeriodSummaryCardModel and buildSelectedDatesSummaryCardModel map Greek fields cleanly`() {
        val dec10 = LocalDate.of(2026, 12, 10)
        val dec12 = LocalDate.of(2026, 12, 12)
        val monthModel = DaySummaryCardRenderer.buildPeriodSummaryCardModel(
            PeriodShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 5,
                totalFeedings = 30,
                totalSupplementMl = 300,
                totalUrineCount = 22,
                totalStoolCount = 9,
                latestWeight = WeightDisplay(3450f, isActual = true, measuredOnDate = dec12),
                latestWeightDelta = null,
                notes = listOf(SummaryNoteEntry(dec10, 9 * 60, "Καλή μέρα")),
            ),
        )
        assertEquals("Σύνοψη μήνα Μαρίας", monthModel.headerTitle)
        assertEquals("5 ημέρες", monthModel.numericDateLabel)
        assertEquals("Δεκέμβριος 2026", monthModel.fullDateLabel)
        assertEquals("30", monthModel.feedingsValue)
        assertEquals("300 ml", monthModel.supplementValue)
        assertEquals("10 ml/θηλ.", monthModel.supplementSubtitle)
        assertEquals("Πραγματική (12/12/2026)", monthModel.weightStatusBadge)
        assertEquals(listOf("• 10/12 09:00 — Καλή μέρα"), monthModel.notes)

        val selectedModel = DaySummaryCardRenderer.buildSelectedDatesSummaryCardModel(
            SelectedDatesShareSummaryInput(
                babyName = null,
                summary = SelectedDatesSummary(
                    selectedDates = listOf(dec10, dec12),
                    loggedDaysCount = 1,
                    totalFeedings = 0,
                    totalSupplementMl = 0,
                    totalUrineCount = 4,
                    totalStoolCount = 1,
                    latestWeight = WeightDisplay(3300f, isActual = false, measuredOnDate = LocalDate.of(2026, 12, 1)),
                    latestWeightDelta = null,
                ),
            ),
        )
        assertEquals("Σύνοψη επιλεγμένων", selectedModel.headerTitle)
        assertEquals("2 ημέρες", selectedModel.numericDateLabel)
        assertEquals("10/12, 12/12 (2026) • 1 με καταγραφή", selectedModel.fullDateLabel)
        assertEquals("χωρίς καταγραφή", selectedModel.feedingsSubtitle)
        assertEquals("χωρίς συμπλήρωμα", selectedModel.supplementSubtitle)
        assertEquals("Από 01/12/2026", selectedModel.weightStatusBadge)
    }

    @Test
    fun `shareChartFileName maps every TimeSeriesMetric to unique chart PNG name`() {
        val date = LocalDate.of(2026, 12, 16)
        val ts = 1_765_886_400_123L
        val suffix = "20251216_120000_123_deadbeef.png"
        assertEquals(
            "chart_feedings_2026-12-16_$suffix",
            DaySummaryShareManager.shareChartFileName(TimeSeriesMetric.FEEDINGS, date, nowEpochMs = ts, nonce = "deadbeef"),
        )
        assertEquals(
            "chart_weight_2026-12-16_$suffix",
            DaySummaryShareManager.shareChartFileName(TimeSeriesMetric.WEIGHT, date, nowEpochMs = ts, nonce = "deadbeef"),
        )
        assertEquals(
            "chart_supplement_ml_2026-12-16_$suffix",
            DaySummaryShareManager.shareChartFileName(TimeSeriesMetric.SUPPLEMENT_ML, date, nowEpochMs = ts, nonce = "deadbeef"),
        )
        assertEquals(
            "chart_supplement_per_feeding_2026-12-16_$suffix",
            DaySummaryShareManager.shareChartFileName(TimeSeriesMetric.SUPPLEMENT_PER_FEEDING, date, nowEpochMs = ts, nonce = "deadbeef"),
        )
        assertEquals(
            "chart_urine_2026-12-16_$suffix",
            DaySummaryShareManager.shareChartFileName(TimeSeriesMetric.URINE_COUNT, date, nowEpochMs = ts, nonce = "deadbeef"),
        )
        assertEquals(
            "chart_stool_2026-12-16_$suffix",
            DaySummaryShareManager.shareChartFileName(TimeSeriesMetric.STOOL_COUNT, date, nowEpochMs = ts, nonce = "deadbeef"),
        )
    }

    @Test
    fun `buildChartShareCardModel handles weight data and empty weight state`() {
        val start = LocalDate.of(2026, 12, 3)
        val end = LocalDate.of(2026, 12, 16)
        val populated = ChartShareCardRenderer.buildChartShareCardModel(
            ChartShareInput(
                metric = TimeSeriesMetric.WEIGHT,
                range = TimeSeriesRange.DAYS_14,
                referenceMonth = YearMonth.of(2026, 12),
                startDate = start,
                endDate = end,
                points = listOf(
                    TimeSeriesPoint(date = start, value = 3200f, hasRecord = true),
                    TimeSeriesPoint(date = LocalDate.of(2026, 12, 10), value = null, hasRecord = false),
                    TimeSeriesPoint(date = end, value = 3450f, hasRecord = true),
                ),
                summaryStats = MetricSummaryStats(
                    minValue = 3200f,
                    maxValue = 3450f,
                    averageValue = 3325f,
                    actualMeasurementsCount = 2,
                ),
            ),
        )
        assertEquals("Μέρα Πρώτη", populated.brandTitle)
        assertEquals("14 ημ.", populated.rangeBadgeLabel)
        assertEquals("Βάρος νεογνού (g)", populated.title)
        assertEquals("03/12 – 16/12/2026", populated.dateRangeLabel)
        assertEquals("Περιλαμβάνονται μόνο πραγματικές ζυγίσεις (χωρίς μεταφορά βάρους)", populated.subtitleNote)
        assertTrue(populated.hasPlotData)
        assertNull(populated.emptyStateMessage)
        assertEquals("3.200 g", populated.minLabel)
        assertEquals("3.325 g", populated.averageLabel)
        assertEquals("3.450 g", populated.maxLabel)

        val empty = ChartShareCardRenderer.buildChartShareCardModel(
            ChartShareInput(
                metric = TimeSeriesMetric.WEIGHT,
                range = TimeSeriesRange.DAYS_7,
                referenceMonth = YearMonth.of(2026, 12),
                startDate = LocalDate.of(2026, 12, 10),
                endDate = end,
                points = listOf(TimeSeriesPoint(date = end, value = null, hasRecord = false)),
                summaryStats = MetricSummaryStats(actualMeasurementsCount = 0),
            ),
        )
        assertFalse(empty.hasPlotData)
        assertEquals("Δεν υπάρχουν καταγεγραμμένες ζυγίσεις για αυτό το διάστημα.", empty.emptyStateMessage)
        assertEquals("—", empty.minLabel)
        assertEquals("—", empty.averageLabel)
        assertEquals("—", empty.maxLabel)
    }

    @Test
    fun `buildChartShareCardModel formats supplement KPI empty state, selected month, and cross-year ranges`() {
        val kpiEmpty = ChartShareCardRenderer.buildChartShareCardModel(
            ChartShareInput(
                metric = TimeSeriesMetric.SUPPLEMENT_PER_FEEDING,
                range = TimeSeriesRange.SELECTED_MONTH,
                referenceMonth = YearMonth.of(2026, 12),
                startDate = LocalDate.of(2026, 12, 1),
                endDate = LocalDate.of(2026, 12, 31),
                points = listOf(TimeSeriesPoint(date = LocalDate.of(2026, 12, 1), value = null, hasRecord = true)),
                summaryStats = MetricSummaryStats(actualMeasurementsCount = 0),
            ),
        )
        assertEquals("Μήνας", kpiEmpty.rangeBadgeLabel)
        assertEquals("Δεκέμβριος 2026 (01/12 – 31/12/2026)", kpiEmpty.dateRangeLabel)
        assertEquals("Υπολογίζεται μόνο για ημέρες με συμπλήρωμα > 0 ml", kpiEmpty.subtitleNote)
        assertFalse(kpiEmpty.hasPlotData)
        assertEquals(
            "Δεν υπάρχουν ημέρες με μη μηδενικό συμπλήρωμα ανά θηλασμό σε αυτό το διάστημα.",
            kpiEmpty.emptyStateMessage,
        )

        val crossYear = ChartShareCardRenderer.buildChartShareCardModel(
            ChartShareInput(
                metric = TimeSeriesMetric.FEEDINGS,
                range = TimeSeriesRange.DAYS_14,
                referenceMonth = YearMonth.of(2027, 1),
                startDate = LocalDate.of(2026, 12, 25),
                endDate = LocalDate.of(2027, 1, 7),
                points = listOf(TimeSeriesPoint(date = LocalDate.of(2027, 1, 7), value = 8f, hasRecord = true)),
                summaryStats = MetricSummaryStats(
                    minValue = 8f,
                    maxValue = 8f,
                    averageValue = 8f,
                    actualMeasurementsCount = 1,
                ),
            ),
        )
        assertEquals("25/12/2026 – 07/01/2027", crossYear.dateRangeLabel)
        assertEquals("Ημερήσια εξέλιξη • 1 ημέρα με καταγραφή", crossYear.subtitleNote)
        assertTrue(crossYear.hasPlotData)
    }

    @Test
    fun `cleanAllSharePngs deletes chart and summary PNGs while cleanOldSharePngs respects grace period and hard cap`() {
        val shareDir = tempFolder.newFolder("share_charts")
        val now = 20_000_000L

        // Within unread grace window (< 60s): kept even past normal maxRetainCount
        val recentFiles = (1..7).map { idx ->
            File(shareDir, "summary_day_2026-12-16_recent_$idx.png").apply {
                writeText("recent$idx")
                setLastModified(now - idx * 1_000L)
            }
        }
        val deletedWithinGrace = DaySummaryShareManager.cleanOldSharePngs(
            shareDir = shareDir,
            category = SharePngCategory.SUMMARY,
            nowEpochMs = now,
            maxRetainCount = 5,
            minAgeToDeleteMs = 60_000L,
            hardMaxCount = 20,
        )
        assertEquals(0, deletedWithinGrace)
        assertTrue(recentFiles.all { it.exists() })

        // Past unread grace window (> 60s): keeps only maxRetainCount newest
        recentFiles.forEachIndexed { idx, file ->
            file.setLastModified(now - 120_000L - idx * 1_000L)
        }
        val deletedAfterGrace = DaySummaryShareManager.cleanOldSharePngs(
            shareDir = shareDir,
            category = SharePngCategory.SUMMARY,
            nowEpochMs = now,
            maxRetainCount = 5,
            minAgeToDeleteMs = 60_000L,
            hardMaxCount = 20,
        )
        assertEquals(2, deletedAfterGrace)
        assertEquals(5, shareDir.listFiles()?.count { it.name.endsWith(".png") })

        // Full reset cleanup removes both summary and chart PNGs, keeping non-PNGs
        val staleChart = File(shareDir, "chart_weight_2026-12-01_a.png").apply { writeText("chart") }
        val keepOther = File(shareDir, "notes.txt").apply { writeText("keep") }
        val deletedAll = DaySummaryShareManager.cleanAllSharePngs(shareDir)
        assertEquals(6, deletedAll)
        assertFalse(staleChart.exists())
        assertTrue(keepOther.exists())
    }

    @Test
    fun `SummarySharePrivacyOptions excludes baby name and notes from text, compact chat, and card models`() {
        val dec10 = LocalDate.of(2026, 12, 10)
        val dec16 = LocalDate.of(2026, 12, 16)
        val notes = listOf(SummaryNoteEntry(dec16, 9 * 60, "Μυστική σημείωση"))

        val dayInput = DayShareSummaryInput(
            babyName = "Μαρία",
            babyGender = BabyGender.GIRL,
            date = dec16,
            feedingCount = 6,
            hasBreastMilk = true,
            totalSupplementMl = 120,
            urineCount = 5,
            stoolCount = 2,
            weightDisplay = WeightDisplay(3450f, isActual = true, measuredOnDate = dec16),
            weightDelta = null,
            notes = notes,
        )
        val monthInput = PeriodShareSummaryInput(
            babyName = "Μαρία",
            babyGender = BabyGender.GIRL,
            periodLabel = "Δεκέμβριος 2026",
            loggedDaysCount = 5,
            totalFeedings = 30,
            totalSupplementMl = 500,
            totalUrineCount = 25,
            totalStoolCount = 10,
            latestWeight = WeightDisplay(3450f, isActual = true, measuredOnDate = dec16),
            latestWeightDelta = null,
            notes = notes,
        )
        val selectedInput = SelectedDatesShareSummaryInput(
            babyName = "Μαρία",
            babyGender = BabyGender.GIRL,
            summary = SelectedDatesSummary(
                selectedDates = listOf(dec10, dec16),
                loggedDaysCount = 2,
                totalFeedings = 12,
                totalSupplementMl = 240,
                totalUrineCount = 10,
                totalStoolCount = 4,
                latestWeight = WeightDisplay(3450f, isActual = true, measuredOnDate = dec16),
                latestWeightDelta = null,
                notes = notes,
            ),
        )

        val noNameNoNotes = SummarySharePrivacyOptions(includeBabyName = false, includeNotes = false)

        // Day
        val dayFull = SummaryShareFormatter.formatDaySummary(dayInput, noNameNoNotes)
        val dayCompact = SummaryShareFormatter.formatDaySummaryCompactChat(dayInput, noNameNoNotes)
        val dayCard = DaySummaryCardRenderer.buildDaySummaryCardModel(dayInput, noNameNoNotes)
        assertFalse(dayFull.contains("ΜΑΡΙΑ"))
        assertFalse(dayFull.contains("Μυστική σημείωση"))
        assertFalse(dayFull.contains("Σημειώσεις:"))
        assertFalse(dayCompact.contains("Μαρία"))
        assertFalse(dayCompact.contains("Μυστική σημείωση"))
        assertEquals("Σύνοψη ημέρας", dayCard.headerTitle)
        assertTrue(dayCard.notes.isEmpty())

        // Month
        val monthFull = SummaryShareFormatter.formatPeriodSummary(monthInput, noNameNoNotes)
        val monthCompact = SummaryShareFormatter.formatPeriodSummaryCompactChat(monthInput, noNameNoNotes)
        val monthCard = DaySummaryCardRenderer.buildPeriodSummaryCardModel(monthInput, noNameNoNotes)
        assertFalse(monthFull.contains("ΜΑΡΙΑ"))
        assertFalse(monthFull.contains("Μυστική σημείωση"))
        assertFalse(monthCompact.contains("Μαρία"))
        assertFalse(monthCompact.contains("Μυστική σημείωση"))
        assertEquals("Σύνοψη μήνα", monthCard.headerTitle)
        assertTrue(monthCard.notes.isEmpty())

        // Selected Dates (exclude name only, keep notes)
        val noNameOnly = SummarySharePrivacyOptions(includeBabyName = false, includeNotes = true)
        val selCompact = SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(selectedInput, noNameOnly)
        val selCard = DaySummaryCardRenderer.buildSelectedDatesSummaryCardModel(selectedInput, noNameOnly)
        assertFalse(selCompact.contains("Μαρία"))
        assertTrue(selCompact.contains("Μυστική σημείωση"))
        assertEquals("Σύνοψη επιλεγμένων", selCard.headerTitle)
        assertEquals(1, selCard.notes.size)

        // Payload helpers
        val payload = SummarySharePayload.Day(dayInput)
        assertTrue(payload.hasBabyName())
        assertTrue(payload.hasNotes())
        val anonymized = payload.applyPrivacy(noNameNoNotes)
        assertFalse(anonymized.hasBabyName())
        assertFalse(anonymized.hasNotes())
    }

    @Test
    fun `compact chat and PNG card models include 3-type feeding breakdown and omit breast-milk suffix`() {
        val dec10 = LocalDate.of(2026, 12, 10)
        val dec12 = LocalDate.of(2026, 12, 12)

        val cases = listOf(
            Triple(FeedingBreakdown.EMPTY, "Θηλασμοί: 10", null),
            Triple(
                FeedingBreakdown(breastOnly = 8, formulaOnly = 0, mixed = 0),
                "Θηλασμοί: 8 (8 μητρικά)",
                "8 μητρικά",
            ),
            Triple(
                FeedingBreakdown(breastOnly = 7, formulaOnly = 0, mixed = 3),
                "Θηλασμοί: 10 (7 μητρικά, 3 μικτοί)",
                "7 μητρικά, 3 μικτοί",
            ),
            Triple(
                FeedingBreakdown(breastOnly = 2, formulaOnly = 2, mixed = 4),
                "Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)",
                "2 μητρικά, 2 συμπλήρωμα, 4 μικτοί",
            ),
            Triple(
                FeedingBreakdown(breastOnly = 1, formulaOnly = 1, mixed = 1),
                "Θηλασμοί: 3 (1 μητρικό, 1 συμπλήρωμα, 1 μικτός)",
                "1 μητρικό, 1 συμπλήρωμα, 1 μικτός",
            ),
        )

        for ((breakdown, expectedSummaryLine, expectedSubtitle) in cases) {
            val total = if (breakdown == FeedingBreakdown.EMPTY) 10 else breakdown.total
            val dayInput = DayShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                date = dec12,
                feedingCount = total,
                mixedFeedingCount = breakdown.mixed,
                feedingBreakdown = breakdown,
                hasBreastMilk = breakdown.breastOnly > 0 || breakdown.mixed > 0,
                totalSupplementMl = 0,
                urineCount = 4,
                stoolCount = 2,
                weightDisplay = null,
                weightDelta = null,
            )
            val monthInput = PeriodShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 3,
                totalFeedings = total,
                totalMixedFeedings = breakdown.mixed,
                feedingBreakdown = breakdown,
                totalSupplementMl = 0,
                totalUrineCount = 12,
                totalStoolCount = 6,
                latestWeight = null,
                latestWeightDelta = null,
            )
            val selectedInput = SelectedDatesShareSummaryInput(
                babyName = "Μαρία",
                babyGender = BabyGender.GIRL,
                summary = SelectedDatesSummary(
                    selectedDates = listOf(dec10, dec12),
                    loggedDaysCount = 2,
                    totalFeedings = total,
                    totalMixedFeedings = breakdown.mixed,
                    feedingBreakdown = breakdown,
                    totalSupplementMl = 0,
                    totalUrineCount = 8,
                    totalStoolCount = 4,
                    latestWeight = null,
                    latestWeightDelta = null,
                ),
            )

            val expectedBullet = "• $expectedSummaryLine"
            val dayCompact = SummaryShareFormatter.formatDaySummaryCompactChat(dayInput)
            val monthCompact = SummaryShareFormatter.formatPeriodSummaryCompactChat(monthInput)
            val selectedCompact = SummaryShareFormatter.formatSelectedDatesSummaryCompactChat(selectedInput)

            assertTrue(dayCompact.lines().contains(expectedBullet))
            assertTrue(monthCompact.lines().contains(expectedBullet))
            assertTrue(selectedCompact.lines().contains(expectedBullet))
            assertFalse(dayCompact.contains("με μητρικό γάλα"))
            assertFalse(dayCompact.contains("(μητρικό)"))
            assertFalse(monthCompact.contains("με μητρικό γάλα"))
            assertFalse(selectedCompact.contains("με μητρικό γάλα"))

            assertEquals(expectedSubtitle, DaySummaryCardRenderer.buildDaySummaryCardModel(dayInput).feedingsSubtitle)
            assertEquals(expectedSubtitle, DaySummaryCardRenderer.buildPeriodSummaryCardModel(monthInput).feedingsSubtitle)
            assertEquals(expectedSubtitle, DaySummaryCardRenderer.buildSelectedDatesSummaryCardModel(selectedInput).feedingsSubtitle)
            assertEquals(
                expectedSubtitle,
                FeedingBreakdownFormatter.formatGreekBreakdownDetails(total, breakdown),
            )
        }
    }

    @Test
    fun `computeMetricTileHeight expands dynamically for wrapped multi-line subtitles`() {
        val noSubHeight = DaySummaryCardRenderer.computeMetricTileHeight(
            labelLineHeight = 28f,
            valueLineHeight = 56f,
            subtitleHeightPx = null,
        )
        assertEquals(156f, noSubHeight, 0.01f)

        val singleLineSubHeight = DaySummaryCardRenderer.computeMetricTileHeight(
            labelLineHeight = 28f,
            valueLineHeight = 56f,
            subtitleHeightPx = 30,
        )
        assertEquals(190f, singleLineSubHeight, 0.01f)

        val multiLineSubHeight = DaySummaryCardRenderer.computeMetricTileHeight(
            labelLineHeight = 28f,
            valueLineHeight = 56f,
            subtitleHeightPx = 96,
        )
        assertTrue("Expected dynamic height > 190f, got $multiLineSubHeight", multiLineSubHeight > 190f)
        assertEquals(250f, multiLineSubHeight, 0.01f)
    }
}
