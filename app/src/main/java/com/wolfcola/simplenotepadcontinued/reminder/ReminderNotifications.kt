package com.wolfcola.simplenotepadcontinued.reminder

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest

class ReminderNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun builder(channel: String, name: Int, importance: Int, note: NoteListRow): Notification.Builder {
        manager.createNotificationChannel(NotificationChannel(channel, context.getString(name), importance))
        val open = PendingIntent.getActivity(
            context, 0, LaunchRequest.openNote(context, note.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // The status bar is visible to other people. Thus a locked note shows no title and no text.
        val lines = if (note.locked) emptyList() else (listOf(note.title) + note.preview.lines()).filter { it.isNotBlank() }
        val title = if (note.locked) context.getString(R.string.locked_note) else lines.firstOrNull() ?: context.getString(R.string.untitled)
        val text = lines.drop(1).joinToString("\n")
        return Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_notes).setContentTitle(title).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .apply { if (text.isNotEmpty()) setContentText(text.replace('\n', ' ')).setStyle(Notification.BigTextStyle().bigText(text)) }
    }

    private fun action(icon: Int, label: String, intent: PendingIntent) =
        Notification.Action.Builder(Icon.createWithResource(context, icon), label, intent).build()

    private fun post(tag: String, id: Long, notification: Notification) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) manager.notify("$tag$id", 0, notification)
    }

    fun showReminder(note: NoteListRow) = post(
        REMINDER, note.id,
        builder(REMINDERS, R.string.reminders, NotificationManager.IMPORTANCE_HIGH, note)
            .setCategory(Notification.CATEGORY_REMINDER)
            .addAction(action(R.drawable.ic_check, context.getString(R.string.done), ReminderReceiver.intent(context, ReminderReceiver.DONE, note.id)))
            .addAction(action(R.drawable.ic_snooze, context.getString(R.string.snooze_10), ReminderReceiver.intent(context, ReminderReceiver.SNOOZE_10, note.id)))
            .addAction(action(R.drawable.ic_snooze, context.getString(R.string.snooze_60), ReminderReceiver.intent(context, ReminderReceiver.SNOOZE_60, note.id)))
            .build(),
    )

    fun cancel(id: Long) = manager.cancel("$REMINDER$id", 0)

    fun showSticky(note: NoteListRow) {
        val unpin = ReminderReceiver.intent(context, ReminderReceiver.UNPIN, note.id)
        post(
            STICKY, note.id,
            builder(STATUS_BAR, R.string.sticky_channel, NotificationManager.IMPORTANCE_LOW, note)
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
        const val STICKY = "sticky-"
    }
}
