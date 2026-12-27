package com.wolfcola.simplenotepadcontinued.reminder

import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderTimesTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun next(first: String, repeat: Repeat, after: String, zone: ZoneId = berlin): String? {
        val r = ReminderTimes.next(LocalDateTime.parse(first), repeat, LocalDateTime.parse(after).atZone(zone).toInstant(), zone)
        return r?.atZone(zone)?.toLocalDateTime()?.toString()
    }

    @Test fun `one time`() {
        assertEquals("2026-05-01T09:00", next("2026-05-01T09:00", Repeat.NONE, "2026-04-01T00:00"))
        assertNull(next("2026-05-01T09:00", Repeat.NONE, "2026-05-01T09:00"))
    }

    @Test fun `the clock time stays the same after daylight saving changes`() {
        assertEquals("2026-03-29T09:00", next("2026-03-01T09:00", Repeat.DAILY, "2026-03-28T09:00"))
        assertEquals("2026-10-25T09:00", next("2026-03-01T09:00", Repeat.DAILY, "2026-10-24T10:00"))
        // 02:30 does not exist on this day in Berlin.
        assertEquals("2026-03-29T03:30", next("2026-03-01T02:30", Repeat.DAILY, "2026-03-28T12:00"))
        assertEquals("2026-03-30T02:30", next("2026-03-01T02:30", Repeat.DAILY, "2026-03-29T12:00"))
    }

    @Test fun `week, month and year`() {
        assertEquals("2026-01-15T09:00", next("2026-01-01T09:00", Repeat.WEEKLY, "2026-01-08T09:00"))
        assertEquals("2026-02-28T09:00", next("2026-01-31T09:00", Repeat.MONTHLY, "2026-01-31T09:00"))
        assertEquals("2026-03-31T09:00", next("2026-01-31T09:00", Repeat.MONTHLY, "2026-02-28T09:00"))
        assertEquals("2028-02-29T09:00", next("2024-02-29T09:00", Repeat.YEARLY, "2027-03-01T00:00"))
        assertEquals("2027-02-28T09:00", next("2024-02-29T09:00", Repeat.YEARLY, "2026-03-01T00:00"))
    }

    @Test fun `an old reminder is fast to calculate and always later than now`() {
        for (r in Repeat.entries.drop(1)) for (day in 1..28) {
            val after = "2126-0${day % 9 + 1}-${"%02d".format(day)}T09:00"
            val n = next("1990-01-31T09:00", r, after)!!
            assert(n > after) { "$r $n" }
        }
    }
}
