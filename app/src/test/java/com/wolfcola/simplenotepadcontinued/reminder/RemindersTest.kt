package com.wolfcola.simplenotepadcontinued.reminder

import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.ItemReminder
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.reminder.ReminderTarget.Item
import java.time.DayOfWeek
import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.reminder.ReminderTarget.Note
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
        reminders.onAlarm(Note(id))
        assertEquals("Dentist", shown.single().extras.getString(Notification.EXTRA_TITLE))
        assertNull(dao.reminder(id)!!.nextAt)
        reminders.done(Note(id))
        assertTrue(shown.isEmpty())
        assertNull(dao.reminder(id))
    }

    @Test fun `a repeating reminder sets the next alarm, and snooze rings again`() = runBlocking {
        val id = app.note("Plants")
        reminders.set(id, LocalDateTime.parse("2026-05-01T09:00"), Repeat.DAILY)
        now = at("2026-05-01T09:00"); reminders.onAlarm(Note(id))
        assertEquals(listOf("2026-05-02T09:00"), alarmTimes())
        reminders.snooze(Note(id), 10)
        assertEquals(listOf("2026-05-01T09:10"), alarmTimes())
        now = at("2026-05-01T09:10"); reminders.onAlarm(Note(id))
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
        reminders.onAlarm(Note(locked)); reminders.onAlarm(Note(gone))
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
        reminders.onAlarm(Note(id))
        assertEquals("Bank", shown.single().extras.getString(Notification.EXTRA_TITLE))
        app.repo.setLocked(id, true)
        reminders.syncReminders(app.repo.notes.first())
        assertEquals("Locked note", shown.single().extras.getString(Notification.EXTRA_TITLE))
        app.repo.trash(listOf(id))
        reminders.syncReminders(app.repo.notes.first())
        assertTrue(shown.isEmpty())
    }

    // ---- Checklist items ----------------------------------------------------------------------

    private suspend fun item(text: String, first: String, repeat: Repeat = Repeat.NONE, days: Int = 0): Pair<Long, Item> {
        val note = app.repo.create(NoteContent(NoteKind.CHECKLIST, "Home", items = listOf(ItemContent(text, reminder = ItemReminder(first, repeat, days)))))
        reminders.syncItems()
        return note to Item(dao.items(note).single().id)
    }
    private suspend fun checked(item: Item) = dao.itemAlarm(item.id)!!.checked
    private fun title(n: Notification) = n.extras.getString(Notification.EXTRA_TITLE)

    @Test fun `an item shows its text and the title of the list, and Done ticks it`() = runBlocking {
        val (_, item) = item("Bins", "2026-05-01T09:00")
        assertEquals(listOf("2026-05-01T09:00"), alarmTimes())
        now = at("2026-05-01T09:00"); reminders.onAlarm(item)
        assertEquals("Bins", title(shown.single()))
        assertEquals("Home", shown.single().extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertTrue(alarmTimes().isEmpty())
        reminders.done(item)
        assertTrue(shown.isEmpty())
        assertTrue(checked(item))
        // The reminder stays in the item, but a new comparison does not start it again.
        reminders.syncItems(); reminders.rescheduleAll()
        assertTrue(shown.isEmpty() && alarmTimes().isEmpty())
    }

    @Test fun `a repeating item loses its tick at the next alarm and rings`() = runBlocking {
        val (_, item) = item("Plants", "2026-05-01T09:00", Repeat.DAILY)
        now = at("2026-05-01T09:00"); reminders.onAlarm(item); reminders.done(item)
        assertTrue(checked(item))
        assertEquals(listOf("2026-05-02T09:00"), alarmTimes())
        now = at("2026-05-02T09:00"); reminders.onAlarm(item)
        assertEquals(false, checked(item))
        assertEquals("Plants", title(shown.single()))
        // The clean-up after the change of the tick must not remove the new notification.
        reminders.syncItems()
        assertEquals(1, shown.size)
        assertEquals(listOf("2026-05-03T09:00"), alarmTimes())
    }

    @Test fun `an item with selected days gets the next permitted day`() = runBlocking {
        val (_, item) = item("Gym", "2026-05-01T09:00", Repeat.WEEKLY, WeekDays.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        assertEquals(listOf("2026-05-04T09:00"), alarmTimes())
        now = at("2026-05-04T09:00"); reminders.onAlarm(item)
        assertEquals(listOf("2026-05-06T09:00"), alarmTimes())
    }

    @Test fun `a ticked item with one alarm does not ring`() = runBlocking {
        val (_, item) = item("Call", "2026-05-01T09:00")
        dao.setChecked(item.id, true)
        now = at("2026-05-01T09:00"); reminders.onAlarm(item)
        assertTrue(shown.isEmpty())
        assertTrue(checked(item))
    }

    @Test fun `a tick stops a snooze, but not the next occurrence`() = runBlocking {
        val (_, item) = item("Plants", "2026-05-01T09:00", Repeat.DAILY)
        now = at("2026-05-01T09:00"); reminders.onAlarm(item); reminders.snooze(item, 10)
        assertEquals(listOf("2026-05-01T09:10"), alarmTimes())
        dao.setChecked(item.id, true)
        now = at("2026-05-01T09:10"); reminders.onAlarm(item)
        assertTrue(shown.isEmpty())
        assertTrue(checked(item))
        assertEquals(listOf("2026-05-02T09:00"), alarmTimes())
    }

    @Test fun `a tick in the app removes the notification`() = runBlocking {
        val (_, item) = item("Bins", "2026-05-01T09:00")
        now = at("2026-05-01T09:00"); reminders.onAlarm(item)
        dao.setChecked(item.id, true); reminders.syncItems()
        assertTrue(shown.isEmpty())
    }

    @Test fun `a changed or removed item reminder changes the alarm`() = runBlocking {
        val (note, item) = item("Bins", "2026-05-01T09:00")
        val content = app.repo.load(note)!!.second
        fun with(r: ItemReminder?) = content.copy(items = content.items.map { it.copy(reminder = r) })
        app.repo.save(note, with(ItemReminder("2026-05-01T12:00"))); reminders.syncItems()
        assertEquals(listOf("2026-05-01T12:00"), alarmTimes())
        // A save of the text only must keep a snooze.
        reminders.snooze(item, 10)
        app.repo.save(note, with(ItemReminder("2026-05-01T12:00")).let { c -> c.copy(items = c.items.map { it.copy(text = "Big bins") }) }); reminders.syncItems()
        assertEquals(listOf("2026-05-01T08:10"), alarmTimes())
        app.repo.save(note, with(null)); reminders.syncItems()
        assertTrue(alarmTimes().isEmpty())
        assertTrue(dao.itemAlarms().isEmpty())
    }

    @Test fun `a deleted item does not ring`() = runBlocking {
        val (note, item) = item("Bins", "2026-05-01T09:00")
        now = at("2026-05-01T09:00"); reminders.onAlarm(item)
        app.repo.save(note, NoteContent(NoteKind.CHECKLIST, "Home", items = listOf(ItemContent("Other")))); reminders.syncItems()
        assertTrue(shown.isEmpty())
        reminders.onAlarm(item); reminders.done(item); reminders.snooze(item, 10)
        assertTrue(shown.isEmpty())
    }

    @Test fun `an item of a locked note shows no text, and in the trash it does not ring`() = runBlocking {
        val (locked, a) = item("secret", "2026-05-01T09:00"); val (gone, b) = item("Gone", "2026-05-01T09:00", Repeat.DAILY)
        dao.setChecked(b.id, true)
        now = at("2026-05-01T09:00"); reminders.onAlarm(a)
        app.repo.setLocked(locked, true); app.repo.trash(listOf(gone)); reminders.syncItems()
        reminders.onAlarm(b)
        assertEquals("Locked note", title(shown.single()))
        assertNull(shown.single().extras.getCharSequence(Notification.EXTRA_TEXT))
        assertTrue(checked(b))
        reminders.done(a)
        assertTrue(checked(a))
    }

    @Test fun `after a restart a missed item shows and the others get their alarm`() = runBlocking {
        item("Missed", "2026-05-01T09:00"); item("Later", "2026-05-03T09:00")
        now = at("2026-05-02T12:00")
        context.getSystemService(AlarmManager::class.java).cancelAll()
        reminders.rescheduleAll()
        assertEquals("Missed", title(shown.single()))
        assertEquals(listOf("2026-05-03T09:00"), alarmTimes())
        zone = ZoneId.of("America/New_York")
        reminders.rescheduleAll()
        assertEquals(listOf("2026-05-03T09:00"), alarmTimes())
    }

    @Test fun `an old or damaged item reminder does not ring`() = runBlocking {
        item("Old", "2026-04-01T09:00"); item("Damaged", "yesterday", Repeat.DAILY)
        reminders.rescheduleAll()
        assertTrue(shown.isEmpty() && alarmTimes().isEmpty())
    }

    @Test fun `a note and an item with the same id are separate`() = runBlocking {
        val (note, item) = item("Bins", "2026-05-01T09:00")
        assertEquals(note, item.id)
        reminders.set(note, LocalDateTime.parse("2026-05-01T10:00"), Repeat.NONE)
        assertEquals(listOf("2026-05-01T09:00", "2026-05-01T10:00"), alarmTimes().sorted())
        now = at("2026-05-01T10:00"); reminders.onAlarm(item); reminders.onAlarm(Note(note))
        assertEquals(2, shown.size)
        reminders.done(Note(note))
        assertEquals("Bins", title(shown.single()))
        assertEquals(false, checked(item))
    }
}
