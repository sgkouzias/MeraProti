package com.dayone.app.domain.formatter

import com.dayone.app.domain.model.FeedingBreakdown
import com.dayone.app.domain.model.FeedingBreakdownItem
import com.dayone.app.domain.model.FeedingType

/**
 * Single source of truth for formatting 3-type feeding breakdowns across month calendar cells,
 * accessibility descriptions, text/clipboard summaries, compact chat shares, and PNG cards.
 */
object FeedingBreakdownFormatter {

    private fun clampBreakdown(total: Int, breakdown: FeedingBreakdown): Triple<Int, Int, Int> {
        val safeTotal = total.coerceAtLeast(0)
        if (safeTotal == 0) return Triple(0, 0, 0)
        val breast = breakdown.safeBreastOnly.coerceAtMost(safeTotal)
        val formula = breakdown.safeFormulaOnly.coerceAtMost((safeTotal - breast).coerceAtLeast(0))
        val mixed = breakdown.safeMixed.coerceAtMost((safeTotal - breast - formula).coerceAtLeast(0))
        return Triple(breast, formula, mixed)
    }

    /**
     * Month cell primary line:
     * - `total <= 0` -> `null` (empty cell indication)
     * - `total > 0` -> `"{total} θηλ."` (e.g. `"8 θηλ."`)
     */
    fun formatMonthCellPrimary(total: Int): String? =
        total.takeIf { it > 0 }?.let { "$it θηλ." }

    fun formatMonthCellPrimary(breakdown: FeedingBreakdown): String? =
        formatMonthCellPrimary(breakdown.total)

    /**
     * Ordered non-zero feeding breakdown items (`BREAST`, `SUPPLEMENT`, `MIXED`) for the month
     * calendar cell's 2nd-line icon row (without parentheses). Omits ONLY zero-count categories
     * and always returns a non-empty list when `total > 0` and breakdown counts are available —
     * including when only 1 type is non-zero.
     */
    fun buildMonthCellBreakdownItems(
        total: Int,
        breakdown: FeedingBreakdown,
    ): List<FeedingBreakdownItem> {
        val (breast, formula, mixed) = clampBreakdown(total, breakdown)
        return buildList(3) {
            if (breast > 0) add(FeedingBreakdownItem(FeedingType.BREAST, breast))
            if (formula > 0) add(FeedingBreakdownItem(FeedingType.SUPPLEMENT, formula))
            if (mixed > 0) add(FeedingBreakdownItem(FeedingType.MIXED, mixed))
        }
    }

    fun buildMonthCellBreakdownItems(breakdown: FeedingBreakdown): List<FeedingBreakdownItem> =
        buildMonthCellBreakdownItems(breakdown.total, breakdown)

    /**
     * Natural Greek breakdown details without surrounding parentheses (omitting zeros),
     * e.g. `"2 μητρικά, 2 συμπλήρωμα, 4 μικτοί"` or `"7 μητρικά, 3 μικτοί"`.
     * Returns `null` when `total <= 0` or no breakdown counts are available.
     */
    fun formatGreekBreakdownDetails(total: Int, breakdown: FeedingBreakdown): String? {
        val (breast, formula, mixed) = clampBreakdown(total, breakdown)
        val parts = buildList {
            if (breast > 0) add(if (breast == 1) "1 μητρικό" else "$breast μητρικά")
            if (formula > 0) add("$formula συμπλήρωμα")
            if (mixed > 0) add(if (mixed == 1) "1 μικτός" else "$mixed μικτοί")
        }
        return if (parts.isEmpty()) null else parts.joinToString(", ")
    }

    /**
     * Full Greek summary line for Day, Month, Selected Dates summaries and accessibility labels:
     * - without breakdown -> `"Θηλασμοί: {total}"`
     * - with breakdown -> `"Θηλασμοί: {total} (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)"`
     */
    fun formatFullGreekSummary(total: Int, breakdown: FeedingBreakdown): String {
        val safeTotal = total.coerceAtLeast(0)
        val details = formatGreekBreakdownDetails(safeTotal, breakdown)
        return if (details != null) {
            "Θηλασμοί: $safeTotal ($details)"
        } else {
            "Θηλασμοί: $safeTotal"
        }
    }

    fun formatFullGreekSummary(breakdown: FeedingBreakdown): String =
        formatFullGreekSummary(breakdown.total, breakdown)
}
