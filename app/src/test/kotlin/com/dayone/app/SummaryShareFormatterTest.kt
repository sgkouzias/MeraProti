package com.dayone.app

import androidx.compose.ui.text.font.FontWeight
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.SummaryNoteEntry
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.domain.usecase.ResolveWeightCarryForwardUseCase
import com.dayone.app.ui.calendar.buildCalendarUiState
import com.dayone.app.ui.components.buildStyledSummaryText
import com.dayone.app.ui.dayentry.DayEntryUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class SummaryShareFormatterTest {

    @Test
    fun `formatDaySummary includes baby name date feedings KPI diapers actual weight and delta`() {
        val text = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Μαρία",
                date = LocalDate.of(2026, 12, 16),
                feedingCount = 8,
                hasBreastMilk = true,
                totalSupplementMl = 310,
                urineCount = 6,
                stoolCount = 3,
                weightDisplay = WeightDisplay(
                    grams = 3450f,
                    isActual = true,
                    measuredOnDate = LocalDate.of(2026, 12, 16),
                ),
                weightDelta = WeightDeltaSummary(
                    currentWeightGrams = 3450f,
                    currentDate = LocalDate.of(2026, 12, 16),
                    previousActualWeightGrams = 3320f,
                    previousActualDate = LocalDate.of(2026, 12, 13),
                    deltaFromPreviousGrams = 130,
                    birthWeightGrams = 3200f,
                    birthDate = LocalDate.of(2026, 12, 1),
                    deltaFromBirthGrams = 250,
                ),
            ),
        )

        val lines = text.lines()
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΜΑΡΙΑΣ", lines[0])
        assertEquals("Ημερομηνία: 16/12/2026", lines[1])
        assertEquals("────────────────────", lines[2])
        assertTrue(lines[3].startsWith("• Θηλασμοί:"))
        assertFalse(text.contains("DayOne • Σύνοψη ημέρας"))
        assertFalse(text.contains("Νεογνό:"))
        assertFalse(text.contains("*"))
        assertTrue(text.lines().contains("• Θηλασμοί: 8"))
        assertFalse(text.contains("(με μητρικό γάλα)"))
        assertFalse(text.contains("(μητρικό)"))
        assertTrue(text.contains("Συμπλήρωμα: 310 ml (38,8 ml/θηλ.)"))
        assertTrue(text.contains("Πάνες: Ούρηση 6 • Κένωση 3"))
        assertTrue(text.contains("πραγματική ζύγιση"))
        assertTrue(text.contains("3,45 kg"))
        assertTrue(text.contains("+130 g από 13/12 • +250 g από γέννηση"))
        assertFalse(text.contains("Σημειώσεις:"))
    }

    @Test
    fun `formatDaySummary omits KPI when supplement is zero and distinguishes carry-forward weight`() {
        val text = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = null,
                date = LocalDate.of(2026, 12, 16),
                feedingCount = 6,
                hasBreastMilk = true,
                totalSupplementMl = 0,
                urineCount = 5,
                stoolCount = 2,
                weightDisplay = WeightDisplay(
                    grams = 3320f,
                    isActual = false,
                    measuredOnDate = LocalDate.of(2026, 12, 13),
                ),
                weightDelta = null,
            ),
        )

        val lines = text.lines()
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ", lines[0])
        assertEquals("Ημερομηνία: 16/12/2026", lines[1])
        assertEquals("────────────────────", lines[2])
        assertFalse(text.contains("Νεογνό:"))
        assertTrue(text.contains("Συμπλήρωμα: 0 ml"))
        assertFalse(text.contains("ml/θηλ."))
        assertTrue(text.contains("από προηγούμενη ζύγιση (13/12/2026)"))
        assertFalse(text.contains("πραγματική ζύγιση"))
    }

    @Test
    fun `formatDaySummary handles missing weight cleanly`() {
        val text = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "  Νίκος  ",
                date = LocalDate.of(2026, 12, 16),
                feedingCount = 0,
                hasBreastMilk = false,
                totalSupplementMl = 40,
                urineCount = 1,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
            ),
        )

        val lines = text.lines()
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΝΙΚΟΥ", lines[0])
        assertEquals("Ημερομηνία: 16/12/2026", lines[1])
        assertEquals("────────────────────", lines[2])
        assertTrue(text.contains("Συμπλήρωμα: 40 ml"))
        assertFalse(text.contains("ml/θηλ."))
        assertTrue(text.contains("Βάρος: Δεν έχει καταχωρηθεί"))
    }

    @Test
    fun `formatPeriodSummary formats monthly totals KPI and weight status`() {
        val withKpi = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Μαρία",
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
            ),
        )

        val withKpiLines = withKpi.lines()
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ ΜΑΡΙΑΣ", withKpiLines[0])
        assertEquals("Μήνας: Δεκέμβριος 2026", withKpiLines[1])
        assertEquals("(10 ημέρες)", withKpiLines[2])
        assertEquals("────────────────────", withKpiLines[3])
        assertTrue(withKpiLines[4].startsWith("• Θηλασμοί:"))
        assertFalse(withKpi.contains("DayOne • Σύνοψη περιόδου"))
        assertFalse(withKpi.contains("Νεογνό:"))
        assertFalse(withKpi.contains("Περίοδος:"))
        assertFalse(withKpi.contains("*"))
        assertTrue(withKpi.contains("Θηλασμοί: 60"))
        assertTrue(withKpi.contains("Συμπλήρωμα: 1500 ml (25 ml/θηλ.)"))
        assertTrue(withKpi.contains("Πάνες: Ούρηση 48 • Κένωση 18"))
        assertTrue(withKpi.contains("πραγματική ζύγιση (16/12/2026) (+120 g από 12/12)"))

        val zeroSupplement = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = null,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 1,
                totalFeedings = 5,
                totalSupplementMl = 0,
                totalUrineCount = 4,
                totalStoolCount = 1,
                latestWeight = WeightDisplay(
                    grams = 3200f,
                    isActual = false,
                    measuredOnDate = LocalDate.of(2026, 11, 29),
                ),
                latestWeightDelta = null,
            ),
        )

        val zeroLines = zeroSupplement.lines()
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ", zeroLines[0])
        assertEquals("Μήνας: Δεκέμβριος 2026", zeroLines[1])
        assertEquals("(1 ημέρα)", zeroLines[2])
        assertEquals("────────────────────", zeroLines[3])
        assertFalse(zeroSupplement.contains("Νεογνό:"))
        assertFalse(zeroSupplement.contains("Περίοδος:"))
        assertTrue(zeroSupplement.contains("Συμπλήρωμα: 0 ml"))
        assertFalse(zeroSupplement.contains("ml/θηλ."))
        assertTrue(zeroSupplement.contains("από προηγούμενη ζύγιση (29/11/2026)"))
        assertFalse(zeroSupplement.contains("Σημειώσεις:"))
    }

    @Test
    fun `formatDaySummary appends trimmed chronological notes with time at the end`() {
        val date = LocalDate.of(2026, 12, 16)
        val text = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Μαρία",
                date = date,
                feedingCount = 4,
                hasBreastMilk = true,
                totalSupplementMl = 80,
                urineCount = 5,
                stoolCount = 2,
                weightDisplay = WeightDisplay(
                    grams = 3450f,
                    isActual = true,
                    measuredOnDate = date,
                ),
                weightDelta = null,
                notes = listOf(
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 14 * 60 + 30, note = "  Ύπνος\nμετά το τάισμα  "),
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 9 * 60 + 15, note = "   \n  "),
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 8 * 60, note = "  Ήρεμο τάισμα  "),
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 14 * 60 + 30, note = "Δεύτερη σημείωση", orderIndex = 1),
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 11 * 60 + 5, note = ""),
                ),
            ),
        )

        val weightIndex = text.indexOf("• Βάρος:")
        val notesIndex = text.indexOf("Σημειώσεις:")
        assertTrue(weightIndex >= 0)
        assertTrue(notesIndex > weightIndex)

        val notesSection = text.substring(notesIndex)
        val expectedNotesSection = listOf(
            "Σημειώσεις:",
            "• 08:00 — Ήρεμο τάισμα",
            "• 14:30 — Ύπνος μετά το τάισμα",
            "• 14:30 — Δεύτερη σημείωση",
        ).joinToString("\n")
        assertEquals(expectedNotesSection, notesSection)
        assertFalse(notesSection.contains("16/12"))
    }

    @Test
    fun `formatDaySummary omits notes section when only blank notes exist`() {
        val date = LocalDate.of(2026, 12, 16)
        val text = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Μαρία",
                date = date,
                feedingCount = 3,
                hasBreastMilk = true,
                totalSupplementMl = 0,
                urineCount = 3,
                stoolCount = 1,
                weightDisplay = null,
                weightDelta = null,
                notes = listOf(
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 8 * 60, note = ""),
                    SummaryNoteEntry(date = date, timeMinutesOfDay = 10 * 60, note = "   \t\n "),
                ),
            ),
        )

        assertFalse(text.contains("Σημειώσεις:"))
        assertFalse(text.endsWith("\n"))
        assertTrue(text.endsWith("• Βάρος: Δεν έχει καταχωρηθεί"))
    }

    @Test
    fun `formatPeriodSummary appends chronological notes with date and time at the end`() {
        val d10 = LocalDate.of(2026, 12, 10)
        val d16 = LocalDate.of(2026, 12, 16)
        val text = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Μαρία",
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 2,
                totalFeedings = 10,
                totalSupplementMl = 200,
                totalUrineCount = 8,
                totalStoolCount = 4,
                latestWeight = WeightDisplay(
                    grams = 3500f,
                    isActual = true,
                    measuredOnDate = d16,
                ),
                latestWeightDelta = null,
                notes = listOf(
                    SummaryNoteEntry(date = d16, timeMinutesOfDay = 18 * 60 + 45, note = "  Μετά το μπάνιο "),
                    SummaryNoteEntry(date = d10, timeMinutesOfDay = 8 * 60, note = "  Πρωινή όρεξη "),
                    SummaryNoteEntry(date = d10, timeMinutesOfDay = 12 * 60, note = "   "),
                    SummaryNoteEntry(date = d16, timeMinutesOfDay = 7 * 60 + 5, note = "Νωρίς το πρωί"),
                ),
            ),
        )

        val weightIndex = text.indexOf("• Βάρος:")
        val notesIndex = text.indexOf("Σημειώσεις:")
        assertTrue(weightIndex >= 0)
        assertTrue(notesIndex > weightIndex)

        val notesSection = text.substring(notesIndex)
        val expectedNotesSection = listOf(
            "Σημειώσεις:",
            "• 10/12 08:00 — Πρωινή όρεξη",
            "• 16/12 07:05 — Νωρίς το πρωί",
            "• 16/12 18:45 — Μετά το μπάνιο",
        ).joinToString("\n")
        assertEquals(expectedNotesSection, notesSection)
    }

    @Test
    fun `formatPeriodSummary omits notes section when only blank notes exist`() {
        val d10 = LocalDate.of(2026, 12, 10)
        val text = SummaryShareFormatter.formatPeriodSummary(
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
                notes = listOf(
                    SummaryNoteEntry(date = d10, timeMinutesOfDay = 9 * 60, note = "   "),
                ),
            ),
        )

        assertFalse(text.contains("Σημειώσεις:"))
        assertTrue(text.endsWith("• Βάρος: Δεν έχει καταχωρηθεί"))
    }

    @Test
    fun `DayEntryUiState and buildCalendarUiState include chronological non-blank notes in share summaries`() {
        val d1 = LocalDate.of(2026, 12, 5)
        val d2 = LocalDate.of(2026, 12, 16)

        val dayState = DayEntryUiState(
            date = d2,
            babyName = "Νίκος",
            feedingSlots = listOf(
                FeedingSlot(
                    id = 2L,
                    dayDate = d2,
                    timeMinutesOfDay = 21 * 60 + 10,
                    feedingType = FeedingType.SUPPLEMENT,
                    amountMl = 60,
                    note = "  Βραδινό  ",
                ),
                FeedingSlot(
                    id = 3L,
                    dayDate = d2,
                    timeMinutesOfDay = 12 * 60,
                    feedingType = FeedingType.BREAST,
                    note = "   ",
                ),
                FeedingSlot(
                    id = 1L,
                    dayDate = d2,
                    timeMinutesOfDay = 6 * 60 + 30,
                    feedingType = FeedingType.BREAST,
                    note = "Πρωινό ξύπνημα",
                ),
            ),
            urineCount = 5,
            stoolCount = 2,
        )

        val daySummary = dayState.shareSummaryText
        assertTrue(daySummary.indexOf("Σημειώσεις:") > daySummary.indexOf("• Βάρος:"))
        assertTrue(
            daySummary.endsWith(
                "Σημειώσεις:\n• 06:30 — Πρωινό ξύπνημα\n• 21:10 — Βραδινό",
            ),
        )

        val calendarState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = d2,
            records = listOf(
                DayRecord(
                    date = d2,
                    urineCount = 5,
                    stoolCount = 2,
                    feedingSlots = dayState.feedingSlots,
                ),
                DayRecord(
                    date = d1,
                    urineCount = 4,
                    stoolCount = 1,
                    feedingSlots = listOf(
                        FeedingSlot(
                            id = 10L,
                            dayDate = d1,
                            timeMinutesOfDay = 10 * 60 + 5,
                            feedingType = FeedingType.MIXED,
                            amountMl = 40,
                            note = " Πολύ ήρεμο ",
                        ),
                    ),
                ),
            ),
            priorWeight = null,
            babyProfile = BabyProfile(name = "Νίκος"),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        )

        val periodSummary = calendarState.periodShareSummaryText
        assertTrue(periodSummary.indexOf("Σημειώσεις:") > periodSummary.indexOf("• Βάρος:"))
        assertTrue(
            periodSummary.endsWith(
                "Σημειώσεις:\n• 05/12 10:05 — Πολύ ήρεμο\n• 16/12 06:30 — Πρωινό ξύπνημα\n• 16/12 21:10 — Βραδινό",
            ),
        )

        val emptyNotesCalendarState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = d2,
            records = listOf(
                DayRecord(
                    date = d1,
                    feedingSlots = listOf(
                        FeedingSlot(
                            id = 11L,
                            dayDate = d1,
                            timeMinutesOfDay = 8 * 60,
                            feedingType = FeedingType.BREAST,
                            note = "   ",
                        ),
                    ),
                ),
            ),
            priorWeight = null,
            babyProfile = null,
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        )
        assertFalse(emptyNotesCalendarState.periodShareSummaryText.contains("Σημειώσεις:"))
    }

    @Test
    fun `formatDaySummary formats personal genitive header with and without gender and handles fallbacks`() {
        val date = LocalDate.of(2026, 12, 18)

        val girlWithGender = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Ιωάννα",
                babyGender = BabyGender.GIRL,
                date = date,
                feedingCount = 7,
                hasBreastMilk = true,
                totalSupplementMl = 0,
                urineCount = 6,
                stoolCount = 2,
                weightDisplay = null,
                weightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΙΩΑΝΝΑΣ", girlWithGender.lines()[0])
        assertEquals("Ημερομηνία: 18/12/2026", girlWithGender.lines()[1])
        assertEquals("────────────────────", girlWithGender.lines()[2])

        val girlWithoutGender = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Ιωάννα",
                babyGender = null,
                date = date,
                feedingCount = 7,
                hasBreastMilk = true,
                totalSupplementMl = 0,
                urineCount = 6,
                stoolCount = 2,
                weightDisplay = null,
                weightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΙΩΑΝΝΑΣ", girlWithoutGender.lines()[0])
        assertEquals("Ημερομηνία: 18/12/2026", girlWithoutGender.lines()[1])
        assertEquals("────────────────────", girlWithoutGender.lines()[2])

        val blankName = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "   ",
                date = date,
                feedingCount = 1,
                hasBreastMilk = false,
                totalSupplementMl = 0,
                urineCount = 1,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ", blankName.lines()[0])
        assertEquals("Ημερομηνία: 18/12/2026", blankName.lines()[1])
        assertEquals("────────────────────", blankName.lines()[2])

        val foreignFallback = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Emma",
                date = date,
                feedingCount = 1,
                hasBreastMilk = false,
                totalSupplementMl = 0,
                urineCount = 1,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ EMMA", foreignFallback.lines()[0])

        val invariableGreekFallback = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Ελισάβετ",
                date = date,
                feedingCount = 1,
                hasBreastMilk = false,
                totalSupplementMl = 0,
                urineCount = 1,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΕΛΙΣΑΒΕΤ", invariableGreekFallback.lines()[0])

        val boyWithGender = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Γιάννης",
                babyGender = BabyGender.BOY,
                date = date,
                feedingCount = 1,
                hasBreastMilk = false,
                totalSupplementMl = 0,
                urineCount = 1,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΓΙΑΝΝΗ", boyWithGender.lines()[0])

        val accentedInitial = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Άννα",
                babyGender = BabyGender.GIRL,
                date = date,
                feedingCount = 1,
                hasBreastMilk = false,
                totalSupplementMl = 0,
                urineCount = 1,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΑΝΝΑΣ", accentedInitial.lines()[0])

        val withDialytikaAndTonos = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Μαΐα",
                babyGender = BabyGender.GIRL,
                date = date,
                feedingCount = 1,
                hasBreastMilk = false,
                totalSupplementMl = 0,
                urineCount = 1,
                stoolCount = 0,
                weightDisplay = null,
                weightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΜΑΪΑΣ", withDialytikaAndTonos.lines()[0])

        val uiState = DayEntryUiState(
            date = date,
            babyName = "Ιωάννα",
            babyGender = BabyGender.GIRL,
        )
        assertTrue(uiState.shareSummaryText.startsWith("ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΙΩΑΝΝΑΣ\nΗμερομηνία: 18/12/2026\n────────────────────"))
    }

    @Test
    fun `buildStyledSummaryText bolds only the first two lines while preserving plain text`() {
        val summaryText = SummaryShareFormatter.formatDaySummary(
            DayShareSummaryInput(
                babyName = "Ιωάννα",
                babyGender = BabyGender.GIRL,
                date = LocalDate.of(2026, 12, 18),
                feedingCount = 4,
                hasBreastMilk = true,
                totalSupplementMl = 0,
                urineCount = 3,
                stoolCount = 1,
                weightDisplay = null,
                weightDelta = null,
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
                FontWeight.Bold to "ΣΥΝΟΨΗ ΗΜΕΡΑΣ ΙΩΑΝΝΑΣ",
                FontWeight.Bold to "Ημερομηνία: 18/12/2026",
            ),
            boldSpans,
        )
        assertEquals("────────────────────", styled.text.lines()[2])

        val unstyled = buildStyledSummaryText(summaryText, boldLineCount = 0)
        assertEquals(summaryText, unstyled.text)
        assertTrue(unstyled.spanStyles.isEmpty())
    }

    @Test
    fun `formatPeriodSummary formats personal genitive header with and without gender and handles fallbacks`() {
        val girlWithGender = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Ιωάννα",
                babyGender = BabyGender.GIRL,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 13,
                totalFeedings = 80,
                totalSupplementMl = 400,
                totalUrineCount = 60,
                totalStoolCount = 24,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ ΙΩΑΝΝΑΣ", girlWithGender.lines()[0])
        assertEquals("Μήνας: Δεκέμβριος 2026", girlWithGender.lines()[1])
        assertEquals("(13 ημέρες)", girlWithGender.lines()[2])
        assertEquals("────────────────────", girlWithGender.lines()[3])

        val girlWithoutGender = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Ιωάννα",
                babyGender = null,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 13,
                totalFeedings = 80,
                totalSupplementMl = 400,
                totalUrineCount = 60,
                totalStoolCount = 24,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ ΙΩΑΝΝΑΣ", girlWithoutGender.lines()[0])

        val boyWithGender = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Γιάννης",
                babyGender = BabyGender.BOY,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 5,
                totalFeedings = 30,
                totalSupplementMl = 0,
                totalUrineCount = 20,
                totalStoolCount = 8,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ ΓΙΑΝΝΗ", boyWithGender.lines()[0])

        val blankName = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "   ",
                babyGender = BabyGender.GIRL,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 0,
                totalFeedings = 0,
                totalSupplementMl = 0,
                totalUrineCount = 0,
                totalStoolCount = 0,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ", blankName.lines()[0])
        assertEquals("Μήνας: Δεκέμβριος 2026", blankName.lines()[1])
        assertEquals("────────────────────", blankName.lines()[2])

        val nullName = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = null,
                babyGender = null,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 1,
                totalFeedings = 4,
                totalSupplementMl = 0,
                totalUrineCount = 3,
                totalStoolCount = 1,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ", nullName.lines()[0])

        val accentedInitial = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Άννα",
                babyGender = BabyGender.GIRL,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 1,
                totalFeedings = 4,
                totalSupplementMl = 0,
                totalUrineCount = 3,
                totalStoolCount = 1,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ ΑΝΝΑΣ", accentedInitial.lines()[0])

        val withDialytikaAndTonos = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Μαΐα",
                babyGender = BabyGender.GIRL,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 1,
                totalFeedings = 4,
                totalSupplementMl = 0,
                totalUrineCount = 3,
                totalStoolCount = 1,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ ΜΑΪΑΣ", withDialytikaAndTonos.lines()[0])

        val foreignFallback = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Emma",
                babyGender = BabyGender.GIRL,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 1,
                totalFeedings = 4,
                totalSupplementMl = 0,
                totalUrineCount = 3,
                totalStoolCount = 1,
                latestWeight = null,
                latestWeightDelta = null,
            ),
        )
        assertEquals("ΣΥΝΟΨΗ ΜΗΝΑ EMMA", foreignFallback.lines()[0])

        val d10 = LocalDate.of(2026, 12, 10)
        val calendarState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = d10,
            records = listOf(
                DayRecord(
                    date = d10,
                    urineCount = 4,
                    stoolCount = 1,
                ),
            ),
            priorWeight = null,
            babyProfile = BabyProfile(name = "Ιωάννα", gender = BabyGender.GIRL),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        )
        assertTrue(
            calendarState.periodShareSummaryText.startsWith(
                "ΣΥΝΟΨΗ ΜΗΝΑ ΙΩΑΝΝΑΣ\nΜήνας: Δεκέμβριος 2026\n(1 ημέρα)\n────────────────────",
            ),
        )
    }

    @Test
    fun `buildStyledSummaryText bolds first two lines of monthly summary while preserving plain text`() {
        val summaryText = SummaryShareFormatter.formatPeriodSummary(
            PeriodShareSummaryInput(
                babyName = "Ιωάννα",
                babyGender = BabyGender.GIRL,
                periodLabel = "Δεκέμβριος 2026",
                loggedDaysCount = 13,
                totalFeedings = 80,
                totalSupplementMl = 400,
                totalUrineCount = 60,
                totalStoolCount = 24,
                latestWeight = null,
                latestWeightDelta = null,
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
                FontWeight.Bold to "ΣΥΝΟΨΗ ΜΗΝΑ ΙΩΑΝΝΑΣ",
                FontWeight.Bold to "Μήνας: Δεκέμβριος 2026",
            ),
            boldSpans,
        )
        assertEquals("(13 ημέρες)", styled.text.lines()[2])
        assertEquals("────────────────────", styled.text.lines()[3])
    }

    @Test
    fun `formatFeedingsSummaryLine handles zero, singular, plural, omitted zeros, and fallback`() {
        assertEquals("Θηλασμοί: 0", SummaryShareFormatter.formatFeedingsSummaryLine(total = 0))
        assertEquals("Θηλασμοί: 10", SummaryShareFormatter.formatFeedingsSummaryLine(total = 10))
        assertEquals(
            "Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)",
            SummaryShareFormatter.formatFeedingsSummaryLine(
                total = 8,
                breakdown = FeedingBreakdown(breastOnly = 2, formulaOnly = 2, mixed = 4),
            ),
        )
        assertEquals(
            "Θηλασμοί: 10 (7 μητρικά, 3 μικτοί)",
            SummaryShareFormatter.formatFeedingsSummaryLine(
                total = 10,
                breakdown = FeedingBreakdown(breastOnly = 7, formulaOnly = 0, mixed = 3),
            ),
        )
        assertEquals(
            "Θηλασμοί: 3 (1 μητρικό, 1 συμπλήρωμα, 1 μικτός)",
            SummaryShareFormatter.formatFeedingsSummaryLine(
                total = 3,
                breakdown = FeedingBreakdown(breastOnly = 1, formulaOnly = 1, mixed = 1),
            ),
        )
        assertEquals(
            "Θηλασμοί: 0",
            SummaryShareFormatter.formatFeedingsSummaryLine(
                total = -2,
                breakdown = FeedingBreakdown(breastOnly = 1, formulaOnly = 1, mixed = 1),
            ),
        )
    }

    @Test
    fun `formatDaySummary and DayEntryUiState use 3-type breakdown and omit breast-milk suffix`() {
        val date = LocalDate.of(2026, 12, 23)
        fun dayStateWith(breast: Int, formula: Int, mixed: Int): DayEntryUiState {
            val slots = buildList {
                repeat(breast) { i ->
                    add(FeedingSlot(id = size + 1L, dayDate = date, timeMinutesOfDay = i * 60, feedingType = FeedingType.BREAST))
                }
                repeat(formula) { i ->
                    add(FeedingSlot(id = size + 1L, dayDate = date, timeMinutesOfDay = 300 + i * 60, feedingType = FeedingType.SUPPLEMENT, amountMl = 60))
                }
                repeat(mixed) { i ->
                    add(FeedingSlot(id = size + 1L, dayDate = date, timeMinutesOfDay = 600 + i * 60, feedingType = FeedingType.MIXED, amountMl = 30))
                }
            }
            return DayEntryUiState(date = date, babyName = "Μαρία", feedingSlots = slots)
        }

        val allThree = dayStateWith(breast = 2, formula = 2, mixed = 4)
        assertEquals(FeedingBreakdown(2, 2, 4), allThree.feedingBreakdown)
        assertTrue(allThree.shareSummaryText.lines().contains("• Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)"))
        assertTrue(allThree.shareSummaryText.contains("• Συμπλήρωμα: 240 ml (30 ml/θηλ.)"))
        assertFalse(allThree.shareSummaryText.contains("(με μητρικό γάλα)"))

        val noFormula = dayStateWith(breast = 7, formula = 0, mixed = 3)
        assertTrue(noFormula.shareSummaryText.lines().contains("• Θηλασμοί: 10 (7 μητρικά, 3 μικτοί)"))
        assertFalse(noFormula.shareSummaryText.contains("(με μητρικό γάλα)"))

        val breastOnly = dayStateWith(breast = 8, formula = 0, mixed = 0)
        assertTrue(breastOnly.shareSummaryText.lines().contains("• Θηλασμοί: 8 (8 μητρικά)"))
        assertFalse(breastOnly.shareSummaryText.contains("(με μητρικό γάλα)"))

        val singulars = dayStateWith(breast = 1, formula = 1, mixed = 1)
        assertTrue(singulars.shareSummaryText.lines().contains("• Θηλασμοί: 3 (1 μητρικό, 1 συμπλήρωμα, 1 μικτός)"))
        assertFalse(singulars.shareSummaryText.contains("(με μητρικό γάλα)"))
    }

    @Test
    fun `formatPeriodSummary and buildCalendarUiState use 3-type breakdown and omit breast-milk suffix`() {
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 11)
        val calendarState = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = d2,
            records = listOf(
                DayRecord(
                    date = d1,
                    feedingSlots = listOf(
                        FeedingSlot(1L, d1, 60, FeedingType.BREAST),
                        FeedingSlot(2L, d1, 180, FeedingType.SUPPLEMENT, amountMl = 40),
                        FeedingSlot(3L, d1, 300, FeedingType.SUPPLEMENT, amountMl = 40),
                        FeedingSlot(4L, d1, 420, FeedingType.MIXED, amountMl = 30),
                    ),
                ),
                DayRecord(
                    date = d2,
                    feedingSlots = listOf(
                        FeedingSlot(5L, d2, 60, FeedingType.BREAST),
                        FeedingSlot(6L, d2, 180, FeedingType.MIXED, amountMl = 30),
                        FeedingSlot(7L, d2, 300, FeedingType.MIXED, amountMl = 30),
                        FeedingSlot(8L, d2, 420, FeedingType.MIXED, amountMl = 30),
                    ),
                ),
            ),
            priorWeight = null,
            babyProfile = BabyProfile(name = "Μαρία", gender = BabyGender.GIRL),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        )

        assertEquals(FeedingBreakdown(2, 2, 4), calendarState.monthFeedingBreakdown)
        assertTrue(
            calendarState.periodShareSummaryText.lines()
                .contains("• Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)"),
        )
        assertTrue(calendarState.periodShareSummaryText.contains("• Συμπλήρωμα: 200 ml (25 ml/θηλ.)"))
        assertFalse(calendarState.periodShareSummaryText.contains("(με μητρικό γάλα)"))
    }
}
