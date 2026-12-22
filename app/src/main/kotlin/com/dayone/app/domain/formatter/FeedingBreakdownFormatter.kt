package com.dayone.app.domain.formatter

import com.dayone.app.domain.model.FeedingBreakdown

/**
 * Single source of truth for formatting 3-type feeding breakdowns across month calendar cells,
 * accessibility descriptions, text/clipboard summaries, compact chat shares, and PNG cards.
 */
object FeedingBreakdownFormatter {

    private const val TOKEN_BREAST = "\u039C" // Greek capital Mu (Μ)
    private const val TOKEN_FORMULA = "\u03A3" // Greek capital Sigma (Σ)
    private const val TOKEN_MIXED = "Mix"
    private const val COMPACT_SEPARATOR = " \u00B7 " // Middle dot with surrounding spaces (" · ")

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
     * Month cell compact 2nd line omitting zeros, using Greek `Μ`/`Σ`, Latin `Mix`,
     * and middle-dot separator `·` (e.g. `"(2Μ · 2Σ · 4Mix)"`, `"(6Μ · 2Mix)"`, `"(8Μ)"`).
     * Returns `null` when `total <= 0` or no breakdown counts are available.
     */
    fun formatMonthCellCompactBreakdown(total: Int, breakdown: FeedingBreakdown): String? {
        val (breast, formula, mixed) = clampBreakdown(total, breakdown)
        val parts = buildList {
            if (breast > 0) add("$breast$TOKEN_BREAST")
            if (formula > 0) add("$formula$TOKEN_FORMULA")
            if (mixed > 0) add("$mixed$TOKEN_MIXED")
        }
        return if (parts.isEmpty()) null else "(${parts.joinToString(COMPACT_SEPARATOR)})"
    }

    fun formatMonthCellCompactBreakdown(breakdown: FeedingBreakdown): String? =
        formatMonthCellCompactBreakdown(breakdown.total, breakdown)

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
