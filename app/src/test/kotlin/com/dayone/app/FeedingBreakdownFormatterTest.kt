package com.dayone.app

import com.dayone.app.domain.formatter.FeedingBreakdownFormatter
import com.dayone.app.domain.model.DayRecord
import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.FeedingBreakdownItem
import com.dayone.app.domain.model.FeedingSlot
import com.dayone.app.domain.model.FeedingType
import com.dayone.app.domain.model.ResolvedDaySummary
import com.dayone.app.ui.calendar.buildCalendarCellContentDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FeedingBreakdownFormatterTest {

    @Test
    fun `FeedingBreakdown aggregates slots records and addition cleanly`() {
        val d1 = LocalDate.of(2026, 12, 20)
        val d2 = LocalDate.of(2026, 12, 21)

        val slots1 = listOf(
            FeedingSlot(1L, d1, 60, FeedingType.BREAST),
            FeedingSlot(2L, d1, 120, FeedingType.BREAST),
            FeedingSlot(3L, d1, 180, FeedingType.SUPPLEMENT, amountMl = 60),
            FeedingSlot(4L, d1, 240, FeedingType.MIXED, amountMl = 40),
        )
        val b1 = FeedingBreakdown.fromSlots(slots1)
        assertEquals(FeedingBreakdown(breastOnly = 2, formulaOnly = 1, mixed = 1), b1)
        assertEquals(4, b1.total)
        assertTrue(b1.hasAnyBreakdown)

        val slots2 = listOf(
            FeedingSlot(5L, d2, 60, FeedingType.SUPPLEMENT, amountMl = 90),
            FeedingSlot(6L, d2, 120, FeedingType.MIXED, amountMl = 30),
            FeedingSlot(7L, d2, 180, FeedingType.MIXED, amountMl = 30),
            FeedingSlot(8L, d2, 240, FeedingType.MIXED, amountMl = 30),
        )
        val b2 = FeedingBreakdown.fromSlots(slots2)
        assertEquals(FeedingBreakdown(breastOnly = 2, formulaOnly = 2, mixed = 4), b1 + b2)

        val fromRecords = FeedingBreakdown.fromRecords(
            listOf(
                DayRecord(date = d1, feedingSlots = slots1),
                DayRecord(date = d2, feedingSlots = slots2),
            ),
        )
        assertEquals(FeedingBreakdown(breastOnly = 2, formulaOnly = 2, mixed = 4), fromRecords)
        assertFalse(FeedingBreakdown.EMPTY.hasAnyBreakdown)
        assertEquals(0, FeedingBreakdown.EMPTY.total)
    }

    @Test
    fun `formatMonthCellPrimary returns null for zero or negative and formatted label for positive`() {
        assertNull(FeedingBreakdownFormatter.formatMonthCellPrimary(0))
        assertNull(FeedingBreakdownFormatter.formatMonthCellPrimary(-3))
        assertEquals("1 θηλ.", FeedingBreakdownFormatter.formatMonthCellPrimary(1))
        assertEquals("8 θηλ.", FeedingBreakdownFormatter.formatMonthCellPrimary(8))
        assertEquals(
            "8 θηλ.",
            FeedingBreakdownFormatter.formatMonthCellPrimary(FeedingBreakdown(2, 2, 4)),
        )
        assertNull(FeedingBreakdownFormatter.formatMonthCellPrimary(FeedingBreakdown.EMPTY))
    }

    @Test
    fun `buildMonthCellBreakdownItems always emits non-zero items including single type and omits zeros`() {
        assertEquals(
            emptyList<FeedingBreakdownItem>(),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(0, FeedingBreakdown.EMPTY),
        )
        assertEquals(
            emptyList<FeedingBreakdownItem>(),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(8, FeedingBreakdown.EMPTY),
        )
        assertEquals(
            emptyList<FeedingBreakdownItem>(),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(0, FeedingBreakdown(2, 2, 4)),
        )
        assertEquals(
            emptyList<FeedingBreakdownItem>(),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(-2, FeedingBreakdown(2, 2, 4)),
        )

        // 3 types (ordered BREAST, SUPPLEMENT, MIXED)
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 2),
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 2),
                FeedingBreakdownItem(FeedingType.MIXED, 4),
            ),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(
                FeedingBreakdown(breastOnly = 2, formulaOnly = 2, mixed = 4),
            ),
        )
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 12),
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 12),
                FeedingBreakdownItem(FeedingType.MIXED, 12),
            ),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(
                FeedingBreakdown(breastOnly = 12, formulaOnly = 12, mixed = 12),
            ),
        )
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 1),
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 1),
                FeedingBreakdownItem(FeedingType.MIXED, 1),
            ),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(FeedingBreakdown(1, 1, 1)),
        )

        // 2 types (zeros omitted)
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 6),
                FeedingBreakdownItem(FeedingType.MIXED, 2),
            ),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(FeedingBreakdown(6, 0, 2)),
        )
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 5),
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 3),
            ),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(FeedingBreakdown(5, 3, 0)),
        )
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 2),
                FeedingBreakdownItem(FeedingType.MIXED, 1),
            ),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(FeedingBreakdown(0, 2, 1)),
        )

        // 1 type only (must ALWAYS still return the single item when total > 0)
        assertEquals(
            listOf(FeedingBreakdownItem(FeedingType.BREAST, 8)),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(FeedingBreakdown(8, 0, 0)),
        )
        assertEquals(
            listOf(FeedingBreakdownItem(FeedingType.SUPPLEMENT, 3)),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(FeedingBreakdown(0, 3, 0)),
        )
        assertEquals(
            listOf(FeedingBreakdownItem(FeedingType.MIXED, 4)),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(FeedingBreakdown(0, 0, 4)),
        )
    }

    @Test
    fun `formatFullGreekSummary and details handle zero, singular, plural, omitted zeros, and fallback`() {
        assertEquals("Θηλασμοί: 0", FeedingBreakdownFormatter.formatFullGreekSummary(0, FeedingBreakdown.EMPTY))
        assertEquals("Θηλασμοί: 0", FeedingBreakdownFormatter.formatFullGreekSummary(-2, FeedingBreakdown(1, 1, 1)))
        assertNull(FeedingBreakdownFormatter.formatGreekBreakdownDetails(0, FeedingBreakdown.EMPTY))
        assertNull(FeedingBreakdownFormatter.formatGreekBreakdownDetails(8, FeedingBreakdown.EMPTY))
        assertEquals("Θηλασμοί: 8", FeedingBreakdownFormatter.formatFullGreekSummary(8, FeedingBreakdown.EMPTY))

        // Singulars
        assertEquals(
            "Θηλασμοί: 1 (1 μητρικό)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(1, 0, 0)),
        )
        assertEquals(
            "Θηλασμοί: 1 (1 συμπλήρωμα)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(0, 1, 0)),
        )
        assertEquals(
            "Θηλασμοί: 1 (1 μικτός)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(0, 0, 1)),
        )
        assertEquals(
            "Θηλασμοί: 3 (1 μητρικό, 1 συμπλήρωμα, 1 μικτός)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(1, 1, 1)),
        )

        // Plurals & prompt examples
        assertEquals(
            "Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(2, 2, 4)),
        )
        assertEquals(
            "Θηλασμοί: 10 (7 μητρικά, 3 μικτοί)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(7, 0, 3)),
        )
        assertEquals(
            "Θηλασμοί: 8 (8 μητρικά)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(8, 0, 0)),
        )
        assertEquals(
            "Θηλασμοί: 5 (5 συμπλήρωμα)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(0, 5, 0)),
        )
        assertEquals(
            "Θηλασμοί: 4 (4 μικτοί)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(0, 0, 4)),
        )
        assertEquals(
            "Θηλασμοί: 3 (2 συμπλήρωμα, 1 μικτός)",
            FeedingBreakdownFormatter.formatFullGreekSummary(FeedingBreakdown(0, 2, 1)),
        )

        // Defensive clamping when breakdown sum exceeds total
        assertEquals(
            "Θηλασμοί: 4 (2 μητρικά, 2 συμπλήρωμα)",
            FeedingBreakdownFormatter.formatFullGreekSummary(
                total = 4,
                breakdown = FeedingBreakdown(breastOnly = 2, formulaOnly = 5, mixed = 3),
            ),
        )
        assertEquals(
            listOf(
                FeedingBreakdownItem(FeedingType.BREAST, 2),
                FeedingBreakdownItem(FeedingType.SUPPLEMENT, 2),
            ),
            FeedingBreakdownFormatter.buildMonthCellBreakdownItems(
                total = 4,
                breakdown = FeedingBreakdown(breastOnly = 2, formulaOnly = 5, mixed = 3),
            ),
        )
    }

    @Test
    fun `buildCalendarCellContentDescription includes full Greek breakdown and omits breast-milk suffix`() {
        val date = LocalDate.of(2026, 12, 23)
        val summary = ResolvedDaySummary(
            date = date,
            feedingCount = 8,
            mixedFeedingCount = 4,
            feedingBreakdown = FeedingBreakdown(breastOnly = 2, formulaOnly = 2, mixed = 4),
            hasBreastMilk = true,
            supplementMl = 240,
            urineCount = 5,
            stoolCount = 2,
            weightDisplay = null,
            hasAnyLoggedData = true,
        )
        val description = buildCalendarCellContentDescription(date, isDayOne = false, summary = summary)
        assertTrue(description.contains("Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)"))
        assertTrue(description.contains("Συμπλήρωμα: 240 ml (30 ml/θηλ.)"))
        assertFalse(description.contains("(με μητρικό γάλα)"))
        assertFalse(description.contains("(μητρικό)"))
    }
}
