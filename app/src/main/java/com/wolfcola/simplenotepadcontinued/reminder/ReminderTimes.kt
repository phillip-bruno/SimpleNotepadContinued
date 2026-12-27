package com.wolfcola.simplenotepadcontinued.reminder

import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Calculates alarm times. The time is local: 09:00 stays 09:00 after a time zone or daylight saving change. */
object ReminderTimes {
    /** The first alarm that is later than [after], or null if there are no more alarms. */
    fun next(first: LocalDateTime, repeat: Repeat, after: Instant, zone: ZoneId): Instant? {
        fun at(n: Long): Instant = when (repeat) {
            Repeat.NONE -> first
            Repeat.DAILY -> first.plusDays(n)
            Repeat.WEEKLY -> first.plusWeeks(n)
            // Always count from the first date. If not, the 31st becomes the 28th after February.
            Repeat.MONTHLY -> first.plusMonths(n)
            Repeat.YEARLY -> first.plusYears(n)
        }.atZone(zone).toInstant()
        if (at(0) > after) return at(0)
        if (repeat == Repeat.NONE) return null
        val days = java.time.Duration.between(at(0), after).toDays()
        val step = when (repeat) { Repeat.DAILY -> 1; Repeat.WEEKLY -> 7; Repeat.MONTHLY -> 31; else -> 366 }
        // Start a small number of steps early, then go forward to the correct one.
        var n = (days / step - 1).coerceAtLeast(0)
        while (at(n) <= after) n++
        return at(n)
    }
}
