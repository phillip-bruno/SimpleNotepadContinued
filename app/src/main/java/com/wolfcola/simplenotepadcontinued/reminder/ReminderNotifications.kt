package com.wolfcola.simplenotepadcontinued.reminder

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Bundle
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.db.ItemAlarmRow
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest

class ReminderNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** @param content the lines of the notification. The first line with text is the title. */
    private fun builder(channel: String, name: Int, importance: Int, noteId: Long, locked: Boolean, content: List<String>): Notification.Builder {
        manager.createNotificationChannel(NotificationChannel(channel, context.getString(name), importance))
        val open = PendingIntent.getActivity(
            context, 0, LaunchRequest.openNote(context, noteId), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // The status bar is visible to other people. Thus a locked note shows no title and no text.
        val lines = if (locked) emptyList() else content.filter { it.isNotBlank() }
        val title = if (locked) context.getString(R.string.locked_note) else lines.firstOrNull() ?: context.getString(R.string.untitled)
        val text = lines.drop(1).joinToString("\n")
        return Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_notes).setContentTitle(title).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE).addExtras(Bundle().apply { putBoolean(HIDDEN, locked) })
            .apply { if (text.isNotEmpty()) setContentText(text.replace('\n', ' ')).setStyle(Notification.BigTextStyle().bigText(text)) }
    }

    private fun action(icon: Int, label: String, intent: PendingIntent) =
        Notification.Action.Builder(Icon.createWithResource(context, icon), label, intent).build()

    private val NoteListRow.lines get() = listOf(title) + preview.lines()

    /** Returns false if the user did not permit notifications. */
    private fun post(tag: String, id: Long, notification: Notification): Boolean {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        manager.notify("$tag$id", 0, notification)
        return true
    }

    /** Reminders that show now must not show the text of a note that the user locked or deleted after the alarm. */
    fun syncReminders(notes: List<NoteListRow>) {
        val byId = notes.associateBy { it.id }
        manager.activeNotifications.filter { it.tag.orEmpty().startsWith(REMINDER) }.forEach { shown ->
            val id = shown.tag.removePrefix(REMINDER).toLongOrNull() ?: return@forEach
            val note = byId[id]
            if (note == null || note.trashedAt != null) cancel(ReminderTarget.Note(id))
            else if (note.locked && !shown.notification.extras.getBoolean(HIDDEN)) showReminder(note, quiet = true)
        }
    }

    /** The same for checklist items. The user can also tick the item in the app or in a widget. */
    fun syncItems(rows: List<ItemAlarmRow>) {
        val byId = rows.associateBy { it.itemId }
        manager.activeNotifications.filter { it.tag.orEmpty().startsWith(ITEM) }.forEach { shown ->
            val id = shown.tag.removePrefix(ITEM).toLongOrNull() ?: return@forEach
            val row = byId[id]
            if (row == null || row.checked || row.trashedAt != null) cancel(ReminderTarget.Item(id))
            else if (row.locked && !shown.notification.extras.getBoolean(HIDDEN)) showReminder(row, quiet = true)
        }
    }

    fun showReminder(note: NoteListRow, quiet: Boolean = false) = showReminder(ReminderTarget.Note(note.id), note.id, note.locked, note.lines, quiet)

    fun showReminder(item: ItemAlarmRow, quiet: Boolean = false) =
        showReminder(ReminderTarget.Item(item.itemId), item.noteId, item.locked, listOf(item.text, item.noteTitle), quiet)

    private fun showReminder(target: ReminderTarget, noteId: Long, locked: Boolean, lines: List<String>, quiet: Boolean) = post(
        prefix(target), target.id,
        builder(REMINDERS, R.string.reminders, NotificationManager.IMPORTANCE_HIGH, noteId, locked, lines)
            .setCategory(Notification.CATEGORY_REMINDER).setOnlyAlertOnce(quiet)
            .addAction(action(R.drawable.ic_check, context.getString(R.string.done), ReminderReceiver.intent(context, ReminderReceiver.DONE, target)))
            .addAction(action(R.drawable.ic_snooze, context.getString(R.string.snooze_10), ReminderReceiver.intent(context, ReminderReceiver.SNOOZE_10, target)))
            .addAction(action(R.drawable.ic_snooze, context.getString(R.string.snooze_60), ReminderReceiver.intent(context, ReminderReceiver.SNOOZE_60, target)))
            .build(),
    )

    private fun prefix(target: ReminderTarget) = if (target is ReminderTarget.Item) ITEM else REMINDER

    fun cancel(target: ReminderTarget) = manager.cancel("${prefix(target)}${target.id}", 0)

    fun showSticky(note: NoteListRow): Boolean {
        val unpin = ReminderReceiver.intent(context, ReminderReceiver.UNPIN, ReminderTarget.Note(note.id))
        return post(
            STICKY, note.id,
            builder(STATUS_BAR, R.string.sticky_channel, NotificationManager.IMPORTANCE_LOW, note.id, note.locked, note.lines)
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
                // Android 14 and later let the user swipe the notification away. That has the same result as "Remove".
                .setDeleteIntent(unpin).addAction(action(R.drawable.ic_close, context.getString(R.string.remove), unpin)).build(),
        )
    }

    fun cancelSticky(id: Long) = manager.cancel("$STICKY$id", 0)

    private companion object {
        const val REMINDERS = "reminders"
        const val STATUS_BAR = "status_bar"
        const val REMINDER = "reminder-"
        const val ITEM = "item-"
        const val STICKY = "sticky-"
        const val HIDDEN = "hidden"
    }
}
