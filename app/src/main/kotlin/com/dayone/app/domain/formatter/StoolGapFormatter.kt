package com.dayone.app.domain.formatter

import com.dayone.app.domain.usecase.StoolGapStatus

/**
 * Formats non-blocking calendar-day stool gap warnings in natural Greek with proper singular/plural
 * inflection.
 */
object StoolGapFormatter {

    /**
     * Returns Greek copy for [daysSince] calendar days without a recorded stool, or `null` when
     * `daysSince <= 0`.
     */
    fun formatDaysWithoutStool(daysSince: Int): String? = when {
        daysSince <= 0 -> null
        daysSince == 1 -> "Χωρίς κένωση 1 ημέρα"
        else -> "Χωρίς κένωση $daysSince ημέρες"
    }

    /**
     * Returns the warning banner text when [status] meets [StoolGapStatus.shouldShowWarning], or
     * `null` otherwise.
     */
    fun formatWarningBanner(status: StoolGapStatus?): String? =
        if (status == null || !status.shouldShowWarning) {
            null
        } else {
            formatDaysWithoutStool(status.daysSince)
        }
}
