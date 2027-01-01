package com.dayone.app.domain.formatter

import com.dayone.app.domain.model.FeedingSlot
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Formats the elapsed time since the most recently recorded [FeedingSlot] in concise Greek
 * relative wording for the welcome screen.
 */
object LastFeedingFormatter {

    const val NO_FEEDING_YET_LABEL = "Δεν έχει καταγραφεί τάισμα ακόμη"

    fun formatRelativeToNow(
        latestSlot: FeedingSlot?,
        now: LocalDateTime,
    ): String {
        if (latestSlot == null) return NO_FEEDING_YET_LABEL
        val hour = (latestSlot.timeMinutesOfDay / 60).coerceIn(0, 23)
        val minute = (latestSlot.timeMinutesOfDay % 60).coerceIn(0, 59)
        val slotDateTime = LocalDateTime.of(latestSlot.dayDate, LocalTime.of(hour, minute))
        val elapsedMinutes = ChronoUnit.MINUTES.between(slotDateTime, now)

        return when {
            elapsedMinutes <= 0L -> "Τελευταίο τάισμα πριν από <1 λεπτό"
            elapsedMinutes == 1L -> "Τελευταίο τάισμα πριν από 1 λεπτό"
            elapsedMinutes < 60L -> "Τελευταίο τάισμα πριν από $elapsedMinutes λεπτά"
            elapsedMinutes < 1440L -> {
                val hours = elapsedMinutes / 60L
                val minutes = elapsedMinutes % 60L
                if (minutes == 0L) {
                    val unit = if (hours == 1L) "ώρα" else "ώρες"
                    "Τελευταίο τάισμα πριν από $hours $unit"
                } else {
                    "Τελευταίο τάισμα πριν από $hours ώρ. $minutes λ."
                }
            }
            else -> {
                val days = elapsedMinutes / 1440L
                val unit = if (days == 1L) "ημέρα" else "ημέρες"
                "Τελευταίο τάισμα πριν από $days $unit"
            }
        }
    }
}
