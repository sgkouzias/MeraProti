package com.dayone.app.domain.formatter

import com.dayone.app.domain.usecase.StoolGapStatus

/**
 * Formats gentle, non-medical, log-based calendar-day stool gap indicators in natural Greek with
 * proper singular/plural inflection. This indicator reflects logged entries only and is not medical
 * advice or a diagnosis.
 */
object StoolGapFormatter {

    /**
     * Returns Greek log-based indicator copy for [daysSince] calendar days without a recorded
     * stool, or `null` when `daysSince <= 0`.
     */
    fun formatDaysWithoutStool(daysSince: Int): String? = when {
        daysSince <= 0 -> null
        daysSince == 1 -> "Χωρίς καταγραφή κένωσης: 1 ημέρα"
        else -> "Χωρίς καταγραφή κένωσης: $daysSince ημέρες"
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
