package com.wolfcola.simplenotepadcontinued.reminder

import com.wolfcola.simplenotepadcontinued.data.ItemReminder
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Days of the week as bits of one number. Monday is the first bit. */
object WeekDays {
    private const val ALL = 0b1111111
    private fun bit(day: DayOfWeek) = 1 shl (day.value - 1)

    fun of(vararg days: DayOfWeek): Int = days.fold(0) { sum, d -> sum or bit(d) }
    fun contains(days: Int, day: DayOfWeek): Boolean = days and bit(day) != 0
    fun toggle(days: Int, day: DayOfWeek): Int = days xor bit(day)

    /** A damaged backup can contain other bits. */
    fun valid(days: Int): Int = days and ALL
}

/** Calculates alarm times. The time is local: 09:00 stays 09:00 after a time zone or daylight saving change. */
object ReminderTimes {
    /**
     * The first alarm that is later than [after], or null if there are no more alarms.
     * @param days only for [Repeat.WEEKLY], see [WeekDays]. 0 = the day of the first date.
     */
    fun next(first: LocalDateTime, repeat: Repeat, after: Instant, zone: ZoneId, days: Int = 0): Instant? {
        if (repeat == Repeat.WEEKLY && WeekDays.valid(days) != 0) return nextDay(first, days, after, zone)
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
        val passed = java.time.Duration.between(at(0), after).toDays()
        val step = when (repeat) { Repeat.DAILY -> 1; Repeat.WEEKLY -> 7; Repeat.MONTHLY -> 31; else -> 366 }
        // Start a small number of steps early, then go forward to the correct one.
        var n = (passed / step - 1).coerceAtLeast(0)
        while (at(n) <= after) n++
        return at(n)
    }

    /** The first date is possibly not one of the [days]. Then the first alarm is on the next permitted day. */
    private fun nextDay(first: LocalDateTime, days: Int, after: Instant, zone: ZoneId): Instant {
        var date = maxOf(first.toLocalDate(), after.atZone(zone).toLocalDate().minusDays(1))
        while (true) {
            val time = date.atTime(first.toLocalTime()).atZone(zone).toInstant()
            if (time > after && WeekDays.contains(days, date.dayOfWeek)) return time
            date = date.plusDays(1)
        }
    }
}

/** The next alarm of a checklist item, or null if there are no more alarms or the date is bad. It does not include a snooze. */
fun ItemReminder.next(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Long? =
    first()?.let { ReminderTimes.next(it, repeat, now, zone, days) }?.toEpochMilli()

/** The first date and time, or null if a damaged backup contains a bad date. */
fun ItemReminder.first(): LocalDateTime? = runCatching { LocalDateTime.parse(firstLocal) }.getOrNull()

/** The times that the user can select with one touch. */
enum class QuickTime {
    ONE_HOUR, FOUR_HOURS, EVENING, TOMORROW, MONDAY;

    companion object {
        /** The quick times that make sense at [now], in the sequence of the list. */
        fun at(now: LocalDateTime): List<Pair<QuickTime, LocalDateTime>> {
            val today = now.toLocalDate()
            val evening = today.atTime(18, 0)
            return listOfNotNull(
                ONE_HOUR to now.plusHours(1),
                FOUR_HOURS to now.plusHours(4),
                (EVENING to evening).takeIf { now < evening },
                TOMORROW to today.plusDays(1).atTime(9, 0),
                // On a Sunday, this is the same as tomorrow.
                (MONDAY to today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atTime(9, 0)).takeIf { now.dayOfWeek != DayOfWeek.SUNDAY },
            )
        }
    }
}
