package com.dayone.app

import androidx.compose.ui.text.font.FontWeight
import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.PeriodShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import com.dayone.app.domain.model.DayRecord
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
        assertTrue(text.contains("Θηλασμοί: 8 (με μητρικό γάλα)"))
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
    fun `formatMixedFeedingsClause and formatFeedingsSummaryLine handle 0, 1, multiple, and clamped bounds`() {
        assertEquals(null, SummaryShareFormatter.formatMixedFeedingsClause(0))
        assertEquals(null, SummaryShareFormatter.formatMixedFeedingsClause(-2))
        assertEquals("εκ των οποίων ο 1 ήταν μικτός", SummaryShareFormatter.formatMixedFeedingsClause(1))
        assertEquals("εκ των οποίων οι 5 ήταν μικτοί", SummaryShareFormatter.formatMixedFeedingsClause(5))

        assertEquals("Θηλασμοί: 0", SummaryShareFormatter.formatFeedingsSummaryLine(total = 0, mixedCount = 0))
        assertEquals("Θηλασμοί: 10", SummaryShareFormatter.formatFeedingsSummaryLine(total = 10, mixedCount = 0))
        assertEquals("Θηλασμοί: 10", SummaryShareFormatter.formatFeedingsSummaryLine(total = 10, mixedCount = -3))
        assertEquals(
            "Θηλασμοί: 10 εκ των οποίων ο 1 ήταν μικτός",
            SummaryShareFormatter.formatFeedingsSummaryLine(total = 10, mixedCount = 1),
        )
        assertEquals(
            "Θηλασμοί: 1 εκ των οποίων ο 1 ήταν μικτός",
            SummaryShareFormatter.formatFeedingsSummaryLine(total = 1, mixedCount = 1),
        )
        assertEquals(
            "Θηλασμοί: 10 εκ των οποίων οι 5 ήταν μικτοί",
            SummaryShareFormatter.formatFeedingsSummaryLine(total = 10, mixedCount = 5),
        )
        assertEquals(
            "Θηλασμοί: 4 εκ των οποίων οι 4 ήταν μικτοί",
            SummaryShareFormatter.formatFeedingsSummaryLine(total = 4, mixedCount = 9),
        )
        assertEquals("Θηλασμοί: 0", SummaryShareFormatter.formatFeedingsSummaryLine(total = -2, mixedCount = 3))
    }

    @Test
    fun `formatDaySummary and DayEntryUiState include mixed feedings for 0, 1, and 5 of 10`() {
        val date = LocalDate.of(2026, 12, 23)
        fun dayStateWithMixed(mixedCount: Int): DayEntryUiState = DayEntryUiState(
            date = date,
            babyName = "Μαρία",
            feedingSlots = List(10) { idx ->
                FeedingSlot(
                    id = idx + 1L,
                    dayDate = date,
                    timeMinutesOfDay = idx * 120,
                    feedingType = if (idx < mixedCount) FeedingType.MIXED else FeedingType.BREAST,
                    amountMl = if (idx < mixedCount) 30 else 0,
                )
            },
        )

        val zeroState = dayStateWithMixed(0)
        assertEquals(0, zeroState.mixedFeedingCount)
        assertTrue(zeroState.shareSummaryText.lines().contains("• Θηλασμοί: 10 (με μητρικό γάλα)"))
        assertFalse(zeroState.shareSummaryText.contains("μικτ"))

        val oneState = dayStateWithMixed(1)
        assertEquals(1, oneState.mixedFeedingCount)
        assertTrue(
            oneState.shareSummaryText.lines()
                .contains("• Θηλασμοί: 10 εκ των οποίων ο 1 ήταν μικτός (με μητρικό γάλα)"),
        )

        val fiveState = dayStateWithMixed(5)
        assertEquals(5, fiveState.mixedFeedingCount)
        assertTrue(
            fiveState.shareSummaryText.lines()
                .contains("• Θηλασμοί: 10 εκ των οποίων οι 5 ήταν μικτοί (με μητρικό γάλα)"),
        )
    }

    @Test
    fun `formatPeriodSummary and buildCalendarUiState include mixed feedings for 0, 1, and 5 of 10`() {
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 11)
        fun calendarStateWithMixed(mixedCount: Int) = buildCalendarUiState(
            month = YearMonth.of(2026, 12),
            today = d2,
            records = listOf(
                DayRecord(
                    date = d1,
                    feedingSlots = List(5) { idx ->
                        FeedingSlot(
                            id = idx + 1L,
                            dayDate = d1,
                            timeMinutesOfDay = idx * 120,
                            feedingType = if (idx < mixedCount) FeedingType.MIXED else FeedingType.SUPPLEMENT,
                            amountMl = 40,
                        )
                    },
                ),
                DayRecord(
                    date = d2,
                    feedingSlots = List(5) { idx ->
                        val globalIdx = idx + 5
                        FeedingSlot(
                            id = globalIdx + 1L,
                            dayDate = d2,
                            timeMinutesOfDay = idx * 120,
                            feedingType = if (globalIdx < mixedCount) FeedingType.MIXED else FeedingType.BREAST,
                        )
                    },
                ),
            ),
            priorWeight = null,
            babyProfile = BabyProfile(name = "Μαρία", gender = BabyGender.GIRL),
            resolveWeightCarryForward = ResolveWeightCarryForwardUseCase(),
        )

        val zeroState = calendarStateWithMixed(0)
        assertEquals(0, zeroState.monthTotalMixedFeedings)
        assertTrue(zeroState.periodShareSummaryText.lines().contains("• Θηλασμοί: 10"))
        assertFalse(zeroState.periodShareSummaryText.contains("μικτ"))

        val oneState = calendarStateWithMixed(1)
        assertEquals(1, oneState.monthTotalMixedFeedings)
        assertTrue(
            oneState.periodShareSummaryText.lines()
                .contains("• Θηλασμοί: 10 εκ των οποίων ο 1 ήταν μικτός"),
        )

        val fiveState = calendarStateWithMixed(5)
        assertEquals(5, fiveState.monthTotalMixedFeedings)
        assertTrue(
            fiveState.periodShareSummaryText.lines()
                .contains("• Θηλασμοί: 10 εκ των οποίων οι 5 ήταν μικτοί"),
        )
    }
}
