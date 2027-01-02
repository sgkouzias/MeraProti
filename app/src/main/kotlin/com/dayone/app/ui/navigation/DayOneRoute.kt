package com.dayone.app.ui.navigation

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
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
    data object DataManagement : DayOneRoute
}

private const val ROUTE_DELIMITER = "|"

/**
 * Serializes a [DayOneRoute] into a compact delimiter-separated token for [DayOneBackStackSaver],
 * preserving route arguments and `sessionId` across configuration changes and process death.
 */
internal fun encodeDayOneRoute(route: DayOneRoute): String = when (route) {
    is DayOneRoute.Welcome -> "welcome"
    is DayOneRoute.Calendar -> "calendar"
    is DayOneRoute.BabyProfile ->
        "baby_profile$ROUTE_DELIMITER${route.isOnboarding}$ROUTE_DELIMITER${route.requiresBirthDateCompletion}$ROUTE_DELIMITER${route.sessionId}"
    is DayOneRoute.DayEntry ->
        "day_entry$ROUTE_DELIMITER${route.date}$ROUTE_DELIMITER${route.sessionId}"
    is DayOneRoute.TimeSeries ->
        "time_series$ROUTE_DELIMITER${route.referenceMonth}"
    is DayOneRoute.DataManagement -> "data_management"
}

/**
 * Restores a single route token produced by [encodeDayOneRoute]; returns `null` for malformed
 * tokens so corrupted saved state safely falls back to the initial route.
 */
internal fun decodeDayOneRoute(encoded: String): DayOneRoute? {
    val parts = encoded.split(ROUTE_DELIMITER)
    return when (parts.firstOrNull()) {
        "welcome" -> if (parts.size == 1) DayOneRoute.Welcome else null
        "calendar" -> if (parts.size == 1) DayOneRoute.Calendar else null
        // Compatibility shim: preserve saved back stacks created on <= v1.2.8.
        "data_management", "google_sheets_sync" -> if (parts.size == 1) DayOneRoute.DataManagement else null
        "baby_profile" -> {
            if (parts.size != 4) return null
            val isOnboarding = parts[1].toBooleanStrictOrNull() ?: return null
            val requiresBirthDate = parts[2].toBooleanStrictOrNull() ?: return null
            val sessionId = parts[3].toLongOrNull() ?: return null
            DayOneRoute.BabyProfile(
                isOnboarding = isOnboarding,
                requiresBirthDateCompletion = requiresBirthDate,
                sessionId = sessionId,
            )
        }
        "day_entry" -> {
            if (parts.size != 3) return null
            val date = runCatching { LocalDate.parse(parts[1]) }.getOrNull() ?: return null
            val sessionId = parts[2].toLongOrNull() ?: return null
            DayOneRoute.DayEntry(date = date, sessionId = sessionId)
        }
        "time_series" -> {
            if (parts.size != 2) return null
            val month = runCatching { YearMonth.parse(parts[1]) }.getOrNull() ?: return null
            DayOneRoute.TimeSeries(referenceMonth = month)
        }
        else -> null
    }
}

internal fun decodeDayOneBackStack(encoded: List<String>): List<DayOneRoute> =
    encoded.mapNotNull(::decodeDayOneRoute)

/**
 * `rememberSaveable` [Saver] preserving the active navigation back stack across orientation
 * changes (`ActivityScenario.recreate()`) without resetting to the home screen.
 */
internal val DayOneBackStackSaver: Saver<SnapshotStateList<DayOneRoute>, Any> = listSaver(
    save = { stack -> stack.map(::encodeDayOneRoute) },
    restore = { encoded ->
        mutableStateListOf<DayOneRoute>().apply {
            addAll(decodeDayOneBackStack(encoded))
        }
    },
)
