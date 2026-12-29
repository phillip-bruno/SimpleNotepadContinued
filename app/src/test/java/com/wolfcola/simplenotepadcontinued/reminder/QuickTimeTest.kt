package com.wolfcola.simplenotepadcontinued.reminder

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class QuickTimeTest {
    private fun at(now: String) = QuickTime.at(LocalDateTime.parse(now)).associate { it.first.name to it.second.toString() }

    @Test fun `a weekday before the evening has all times`() {
        assertEquals(
            // 2026-05-06 is a Wednesday.
            mapOf(
                "ONE_HOUR" to "2026-05-06T11:20", "FOUR_HOURS" to "2026-05-06T14:20", "EVENING" to "2026-05-06T18:00",
                "TOMORROW" to "2026-05-07T09:00", "MONDAY" to "2026-05-11T09:00",
            ),
            at("2026-05-06T10:20"),
        )
    }

    @Test fun `the evening is not an option after 18 o'clock`() {
        assertEquals("2026-05-06T18:00", at("2026-05-06T17:59")["EVENING"])
        assertEquals(null, at("2026-05-06T18:00")["EVENING"])
        assertEquals("2026-05-07T02:30", at("2026-05-06T22:30")["FOUR_HOURS"])
    }

    @Test fun `next Monday is always after tomorrow or later`() {
        assertEquals("2026-05-18T09:00", at("2026-05-11T08:00")["MONDAY"])
        assertEquals(null, at("2026-05-10T08:00")["MONDAY"])
        assertEquals("2026-05-11T09:00", at("2026-05-10T08:00")["TOMORROW"])
    }
}
