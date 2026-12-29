package com.wolfcola.simplenotepadcontinued.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.wolfcola.simplenotepadcontinued.data.ItemReminder
import com.wolfcola.simplenotepadcontinued.data.SettingsRepository
import com.wolfcola.simplenotepadcontinued.data.db.ItemAlarmEntity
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

/** What rings: a full note, or one item of a checklist. */
sealed interface ReminderTarget {
    val id: Long
    data class Note(override val id: Long) : ReminderTarget
    data class Item(override val id: Long) : ReminderTarget
}

/** A reminder of a note or of an item. The alarm logic is the same for both. */
private data class Alarm(
    val target: ReminderTarget,
    val firstLocal: String,
    val repeat: Repeat,
    val days: Int,
    val nextAt: Long? = null,
    val snoozedUntil: Long? = null,
    val firedAt: Long? = null,
) {
    val time: Long? get() = snoozedUntil ?: nextAt
}

private fun ReminderEntity.toAlarm() = Alarm(ReminderTarget.Note(noteId), firstLocal, repeat, repeatDays, nextAt, snoozedUntil, firedAt)
private fun ItemAlarmEntity.toAlarm() = Alarm(ReminderTarget.Item(itemId), firstLocal, repeat, repeatDays, nextAt, snoozedUntil, firedAt)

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

    /** Sets the reminder of a note. The reminder of a checklist item is a part of the item: see [syncItems]. */
    suspend fun set(noteId: Long, first: LocalDateTime, repeat: Repeat, days: Int = 0) = lock.withLock {
        start(Alarm(ReminderTarget.Note(noteId), first.toString(), repeat, days))
    }

    suspend fun remove(noteId: Long) = lock.withLock {
        dao.deleteReminder(noteId)
        val target = ReminderTarget.Note(noteId)
        alarms.cancel(alarmIntent(target))
        notifications.cancel(target)
    }

    /** Starts a new or changed reminder. */
    private suspend fun start(alarm: Alarm) {
        val started = alarm.copy(nextAt = nextOf(alarm))
        save(started)
        notifications.cancel(alarm.target)
        schedule(started)
    }

    /** The next regular time of the alarm. A damaged backup can contain a bad date. Such a reminder does not ring. */
    private fun nextOf(a: Alarm): Long? = ItemReminder(a.firstLocal, a.repeat, a.days).next(Instant.ofEpochMilli(now()), zone())

    private suspend fun load(target: ReminderTarget): Alarm? = when (target) {
        is ReminderTarget.Note -> dao.reminder(target.id)?.toAlarm()
        is ReminderTarget.Item -> dao.itemAlarm(target.id)?.alarm?.toAlarm()
    }

    private suspend fun save(a: Alarm) = when (a.target) {
        is ReminderTarget.Note -> dao.putReminder(ReminderEntity(a.target.id, a.firstLocal, a.repeat, a.nextAt, a.snoozedUntil, a.firedAt, a.days))
        is ReminderTarget.Item -> dao.putItemAlarm(ItemAlarmEntity(a.target.id, a.firstLocal, a.repeat, a.days, a.nextAt, a.snoozedUntil, a.firedAt))
    }

    private fun schedule(a: Alarm) {
        val time = a.time
        val intent = alarmIntent(a.target)
        if (time == null) { alarms.cancel(intent); return }
        // The user can remove the permission at any time, also between the check and the call.
        try {
            if (canBeExact()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
        } catch (_: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
        }
    }

    private fun alarmIntent(target: ReminderTarget) = ReminderReceiver.intent(context, ReminderReceiver.ALARM, target)

    /** The alarm time is here. */
    suspend fun onAlarm(target: ReminderTarget): Unit = lock.withLock { fireIfDue(load(target) ?: return) }

    private suspend fun fireIfDue(a: Alarm) {
        val time = a.time ?: return
        val current = now()
        // An old alarm can still arrive after the user selects a different time.
        if (time > current + EARLY_MS) { schedule(a); return }
        val updated = a.copy(nextAt = if (a.repeat == Repeat.NONE) null else nextOf(a), snoozedUntil = null, firedAt = current)
        when (a.target) {
            is ReminderTarget.Note -> {
                save(updated)
                dao.listRow(a.target.id)?.takeIf { it.trashedAt == null }?.let { notifications.showReminder(it) }
            }
            is ReminderTarget.Item -> {
                // A tick is for one occurrence. A new occurrence clears it, but the end of a snooze does not.
                val again = a.repeat != Repeat.NONE && a.nextAt != null && a.nextAt <= current + EARLY_MS
                val row = dao.itemAlarm(a.target.id)?.takeIf { it.trashedAt == null }
                if (row != null && row.checked && again) dao.setCheckedByReminder(row.itemId, false)
                save(updated)
                if (row != null && (!row.checked || again)) notifications.showReminder(row)
            }
        }
        schedule(updated)
    }

    /**
     * Makes the alarms equal to the reminders of the checklist items. The editor, undo, an earlier
     * version, a restore or a move can change them. Only this function starts and stops item alarms.
     */
    suspend fun syncItems() = lock.withLock { syncItemAlarms() }

    private suspend fun syncItemAlarms() {
        for (row in dao.itemAlarms()) {
            val target = ReminderTarget.Item(row.itemId)
            val alarm = row.alarm
            if (row.remindAt == null) {
                dao.deleteItemAlarm(row.itemId)
                alarms.cancel(alarmIntent(target))
                notifications.cancel(target)
            } else if (alarm == null || alarm.firstLocal != row.remindAt || alarm.repeat != row.repeat || alarm.repeatDays != row.repeatDays) {
                start(Alarm(target, row.remindAt, row.repeat, row.repeatDays))
            }
        }
        notifications.syncItems(dao.itemAlarms())
    }

    /**
     * Sets all alarms again: after a restart, an update, a restore, or a clock change.
     * A reminder that was missed while the phone was off shows now.
     */
    suspend fun rescheduleAll() = lock.withLock {
        syncItemAlarms()
        val items = dao.itemAlarms().filter { it.trashedAt == null }.mapNotNull { it.alarm?.toAlarm() }
        for (a in dao.activeReminders().map { it.toAlarm() } + items) {
            val due = a.time ?: continue
            if (due <= now()) { fireIfDue(a); continue }
            // The local time is the same, but the time zone can be different.
            val updated = a.copy(nextAt = a.nextAt?.let { nextOf(a) })
            if (updated != a) save(updated)
            if (updated.nextAt == null && a.nextAt != null && a.snoozedUntil == null) fireIfDue(updated.copy(nextAt = now())) else schedule(updated)
        }
    }

    suspend fun snooze(target: ReminderTarget, minutes: Long): Unit = lock.withLock {
        notifications.cancel(target)
        val updated = (load(target) ?: return).copy(snoozedUntil = now() + TimeUnit.MINUTES.toMillis(minutes), firedAt = null)
        save(updated)
        schedule(updated)
    }

    /** The user completed the reminder. A repeating reminder continues. */
    suspend fun done(target: ReminderTarget): Unit = lock.withLock {
        notifications.cancel(target)
        if (target is ReminderTarget.Item) dao.setCheckedByReminder(target.id, true)
        val a = load(target) ?: return
        if (a.time == null && target is ReminderTarget.Note) dao.deleteReminder(target.id) else save(a.copy(firedAt = null))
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
