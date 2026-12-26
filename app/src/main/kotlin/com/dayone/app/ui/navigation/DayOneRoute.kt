package com.dayone.app.ui.navigation

import java.time.LocalDate
import java.time.YearMonth

/**
 * Navigation destinations managed by [com.dayone.app.ui.DayOneNavHost].
 */
sealed interface DayOneRoute {
    data object Welcome : DayOneRoute
    data object Calendar : DayOneRoute

    /** Baby profile setup or edit route; [sessionId] scopes temporary photo state per visit. */
    data class BabyProfile(
        val isOnboarding: Boolean = false,
        val requiresBirthDateCompletion: Boolean = isOnboarding,
        val sessionId: Long = System.nanoTime(),
    ) : DayOneRoute

    /**
     * Daily care entry route for [date].
     *
     * [sessionId] identifies each navigation visit so the shared `DayEntryViewModel` resets draft
     * state only when entering a new session while preserving edits across recompositions.
     */
    data class DayEntry(
        val date: LocalDate,
        val sessionId: Long = System.nanoTime(),
    ) : DayOneRoute

    data class TimeSeries(val referenceMonth: YearMonth) : DayOneRoute
    data object GoogleSheetsSync : DayOneRoute
}
