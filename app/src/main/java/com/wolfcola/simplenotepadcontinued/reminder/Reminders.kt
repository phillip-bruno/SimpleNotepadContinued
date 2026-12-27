package com.wolfcola.simplenotepadcontinued.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.wolfcola.simplenotepadcontinued.data.SettingsRepository
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.data.db.NotesDao
import com.wolfcola.simplenotepadcontinued.data.db.ReminderEntity
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Sets the alarms. The database is the source of truth, because Android deletes all alarms at a restart. */
class Reminders(
    private val context: Context,
    private val dao: NotesDao,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = ReminderNotifications(context)
    private val lock = Mutex()

    /** If false, Android can deliver an alarm some minutes late. */
    fun canBeExact(): Boolean = alarms.canScheduleExactAlarms()

    suspend fun set(noteId: Long, first: LocalDateTime, repeat: Repeat) = lock.withLock {
        val next = ReminderTimes.next(first, repeat, Instant.ofEpochMilli(now()), zone())?.toEpochMilli()
        val reminder = ReminderEntity(noteId, first.toString(), repeat, next)
        dao.putReminder(reminder)
        notifications.cancel(noteId)
        schedule(reminder)
    }

    suspend fun remove(noteId: Long) = lock.withLock {
        dao.deleteReminder(noteId)
        alarms.cancel(alarmIntent(noteId))
        notifications.cancel(noteId)
    }

    private fun schedule(r: ReminderEntity) {
        val time = r.snoozedUntil ?: r.nextAt
        val intent = alarmIntent(r.noteId)
        if (time == null) { alarms.cancel(intent); return }
        // The user can remove the permission at any time, also between the check and the call.
        try {
            if (canBeExact()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
        } catch (_: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
        }
    }

    private fun alarmIntent(noteId: Long) = ReminderReceiver.intent(context, ReminderReceiver.ALARM, noteId)

    /** The alarm time is here. */
    suspend fun onAlarm(noteId: Long): Unit = lock.withLock { fireIfDue(dao.reminder(noteId) ?: return) }

    private suspend fun fireIfDue(r: ReminderEntity) {
        val time = r.snoozedUntil ?: r.nextAt ?: return
        val current = now()
        // An old alarm can still arrive after the user selects a different time.
        if (time > current + EARLY_MS) { schedule(r); return }
        val first = LocalDateTime.parse(r.firstLocal)
        val next = if (r.repeat == Repeat.NONE) null else ReminderTimes.next(first, r.repeat, Instant.ofEpochMilli(current), zone())?.toEpochMilli()
        val updated = r.copy(nextAt = next, snoozedUntil = null, firedAt = current)
        dao.putReminder(updated)
        dao.listRow(r.noteId)?.takeIf { it.trashedAt == null }?.let { notifications.showReminder(it) }
        schedule(updated)
    }

    /**
     * Sets all alarms again: after a restart, an update, a restore, or a clock change.
     * A reminder that was missed while the phone was off shows now.
     */
    suspend fun rescheduleAll() = lock.withLock {
        for (r in dao.activeReminders()) {
            val due = r.snoozedUntil ?: r.nextAt
            if (due != null && due <= now()) { fireIfDue(r); continue }
            // The local time is the same, but the time zone can be different.
            val next = r.nextAt?.let {
                ReminderTimes.next(LocalDateTime.parse(r.firstLocal), r.repeat, Instant.ofEpochMilli(now()), zone())?.toEpochMilli()
            }
            val updated = r.copy(nextAt = next)
            if (updated != r) dao.putReminder(updated)
            if (next == null && r.nextAt != null && r.snoozedUntil == null) fireIfDue(updated.copy(nextAt = now())) else schedule(updated)
        }
    }

    suspend fun snooze(noteId: Long, minutes: Long): Unit = lock.withLock {
        notifications.cancel(noteId)
        val r = dao.reminder(noteId) ?: return
        val updated = r.copy(snoozedUntil = now() + TimeUnit.MINUTES.toMillis(minutes), firedAt = null)
        dao.putReminder(updated)
        schedule(updated)
    }

    /** The user completed the reminder. A repeating reminder continues. */
    suspend fun done(noteId: Long): Unit = lock.withLock {
        notifications.cancel(noteId)
        val r = dao.reminder(noteId) ?: return
        if (r.nextAt == null && r.snoozedUntil == null) dao.deleteReminder(noteId) else dao.putReminder(r.copy(firedAt = null))
    }

    // ---- Notes in the status bar --------------------------------------------------------------

    fun setSticky(noteId: Long, on: Boolean) {
        if (!on) notifications.cancelSticky(noteId)
        settings.update { it.copy(stickyNotes = if (on) (it.stickyNotes + noteId).distinct() else it.stickyNotes - noteId) }
    }

    private var shown = emptyMap<Long, NoteListRow>()

    /** Keeps the notifications equal to the notes. After a restart, [shown] is empty and all of them show again. */
    fun syncSticky(notes: List<NoteListRow>, ids: List<Long>) {
        val wanted = notes.filter { it.id in ids && it.trashedAt == null }.associateBy { it.id }
        (shown.keys - wanted.keys).forEach(notifications::cancelSticky)
        // Without the permission, a notification does not show. Then the next call tries again.
        shown = wanted.filterValues { shown[it.id] == it || notifications.showSticky(it) }
    }

    /** Hides the text of a reminder that shows now, if the note is locked now. */
    fun syncReminders(notes: List<NoteListRow>) = notifications.syncReminders(notes)

    /** Changes when the user possibly permitted notifications. */
    val refreshes = MutableStateFlow(0)
    fun refresh() = refreshes.update { it + 1 }

    private companion object { const val EARLY_MS = 1_000L }
}

/** Adds the note to the calendar app. The user confirms the event there. */
fun calendarIntent(title: String, text: String, begin: Long?): Intent = Intent(Intent.ACTION_INSERT)
    .setData(Uri.parse("content://com.android.calendar/events"))
    .putExtra(android.provider.CalendarContract.Events.TITLE, title)
    .putExtra(android.provider.CalendarContract.Events.DESCRIPTION, text)
    .apply { begin?.let { putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) } }
