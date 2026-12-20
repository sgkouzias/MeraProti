package com.dayone.app

import com.dayone.app.domain.formatter.DayShareSummaryInput
import com.dayone.app.domain.formatter.SummaryShareFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.SummaryNoteEntry
import com.dayone.app.domain.model.WeightDeltaSummary
import com.dayone.app.domain.model.WeightDisplay
import com.dayone.app.ui.dayentry.DayEntryUiState
import com.dayone.app.ui.share.DaySummaryCardRenderer
import com.dayone.app.ui.share.DaySummaryShareManager
import com.dayone.app.ui.share.LogoBounds
import com.dayone.app.ui.share.SummaryCardLogoLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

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
            "• Θηλασμοί: 8 (μητρικό)",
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
        assertEquals("με μητρικό γάλα", model.feedingsSubtitle)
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
    fun `DaySummaryShareManager formats date filename and cleans only old png files`() {
        assertEquals(
            "summary_2026-12-16.png",
            DaySummaryShareManager.shareFileNameForDate(LocalDate.of(2026, 12, 16)),
        )

        val shareDir = tempFolder.newFolder("share")
        val oldPng1 = File(shareDir, "summary_2026-12-14.png").apply { writeText("old1") }
        val oldPng2 = File(shareDir, "OLD.PNG").apply { writeText("old2") }
        val keepTxt = File(shareDir, "notes.txt").apply { writeText("keep") }
        val subDir = File(shareDir, "nested").apply { mkdirs() }
        val nestedPng = File(subDir, "nested.png").apply { writeText("keep-nested") }

        val deletedCount = DaySummaryShareManager.cleanOldSharePngs(shareDir)
        assertEquals(2, deletedCount)
        assertFalse(oldPng1.exists())
        assertFalse(oldPng2.exists())
        assertTrue(keepTxt.exists())
        assertTrue(nestedPng.exists())
    }
}
