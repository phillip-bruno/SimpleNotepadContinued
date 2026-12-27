package com.wolfcola.simplenotepadcontinued.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class RemindersTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val app = TestApp()
    private val dao = app.repo.dao
    private var zone = ZoneId.of("Europe/Berlin")
    private var now = at("2026-05-01T08:00")
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val shown get() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
    private val reminders = Reminders(context, dao, app.container.settings, { now }, { zone })

    private fun at(t: String) = LocalDateTime.parse(t).atZone(zone).toInstant().toEpochMilli()
    private fun alarmTimes() = alarms.scheduledAlarms.map { Instant.ofEpochMilli(it.triggerAtMs).atZone(zone).toLocalDateTime().toString() }

    @Before fun permit() { shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS) }

    @Test fun `an alarm shows the note one time`() = runBlocking {
        val id = app.note("Dentist", "Room 5")
        reminders.set(id, LocalDateTime.parse("2026-05-01T09:00"), Repeat.NONE)
        assertEquals(listOf("2026-05-01T09:00"), alarmTimes())
        now = at("2026-05-01T09:00")
        reminders.onAlarm(id)
        assertEquals("Dentist", shown.single().extras.getString(Notification.EXTRA_TITLE))
        assertNull(dao.reminder(id)!!.nextAt)
        reminders.done(id)
        assertTrue(shown.isEmpty())
        assertNull(dao.reminder(id))
    }

    @Test fun `a repeating reminder sets the next alarm, and snooze rings again`() = runBlocking {
        val id = app.note("Plants")
        reminders.set(id, LocalDateTime.parse("2026-05-01T09:00"), Repeat.DAILY)
        now = at("2026-05-01T09:00"); reminders.onAlarm(id)
        assertEquals(listOf("2026-05-02T09:00"), alarmTimes())
        reminders.snooze(id, 10)
        assertEquals(listOf("2026-05-01T09:10"), alarmTimes())
        now = at("2026-05-01T09:10"); reminders.onAlarm(id)
        assertEquals(listOf("2026-05-02T09:00"), alarmTimes())
        assertEquals(1, shown.size)
    }

    @Test fun `after a restart a missed reminder shows and the others get their alarm`() = runBlocking {
        val missed = app.note("Missed"); val later = app.note("Later")
        reminders.set(missed, LocalDateTime.parse("2026-05-01T09:00"), Repeat.NONE)
        reminders.set(later, LocalDateTime.parse("2026-05-03T09:00"), Repeat.NONE)
        now = at("2026-05-02T12:00")
        context.getSystemService(AlarmManager::class.java).cancelAll()
        reminders.rescheduleAll()
        assertEquals("Missed", shown.single().extras.getString(Notification.EXTRA_TITLE))
        assertEquals(listOf("2026-05-03T09:00"), alarmTimes())
    }

    @Test fun `the clock time stays the same in a new time zone`() = runBlocking {
        val id = app.note("Call")
        reminders.set(id, LocalDateTime.parse("2026-05-03T09:00"), Repeat.NONE)
        zone = ZoneId.of("America/New_York")
        reminders.rescheduleAll()
        assertEquals(listOf("2026-05-03T09:00"), alarmTimes())
    }

    @Test fun `a locked note shows no text and a note in the trash does not ring`() = runBlocking {
        val locked = app.note("Bank", "secret"); val gone = app.note("Gone")
        app.repo.setLocked(locked, true)
        listOf(locked, gone).forEach { reminders.set(it, LocalDateTime.parse("2026-05-01T09:00"), Repeat.NONE) }
        app.repo.trash(listOf(gone))
        now = at("2026-05-01T09:00")
        reminders.onAlarm(locked); reminders.onAlarm(gone)
        val n = shown.single()
        assertEquals("Locked note", n.extras.getString(Notification.EXTRA_TITLE))
        assertNull(n.extras.getCharSequence(Notification.EXTRA_TEXT))
    }

    @Test fun `a note in the status bar follows the note`() = runBlocking {
        val id = app.note("Gate code", "42")
        reminders.syncSticky(app.repo.notes.first(), listOf(id))
        assertNotNull(shown.single())
        app.repo.trash(listOf(id))
        reminders.syncSticky(app.repo.notes.first(), listOf(id))
        assertTrue(shown.isEmpty())
    }

    @Test fun `a lock hides the text of a reminder that shows now`() = runBlocking {
        val id = app.note("Bank", "secret")
        reminders.set(id, LocalDateTime.parse("2026-05-01T09:00"), Repeat.NONE)
        now = at("2026-05-01T09:00")
        reminders.onAlarm(id)
        assertEquals("Bank", shown.single().extras.getString(Notification.EXTRA_TITLE))
        app.repo.setLocked(id, true)
        reminders.syncReminders(app.repo.notes.first())
        assertEquals("Locked note", shown.single().extras.getString(Notification.EXTRA_TITLE))
        app.repo.trash(listOf(id))
        reminders.syncReminders(app.repo.notes.first())
        assertTrue(shown.isEmpty())
    }
}
