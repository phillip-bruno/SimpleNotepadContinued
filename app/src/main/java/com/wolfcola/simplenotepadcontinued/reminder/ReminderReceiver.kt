package com.wolfcola.simplenotepadcontinued.reminder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.wolfcola.simplenotepadcontinued.NotepadApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Receives alarms and notification buttons. It is not exported. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val data = intent.data ?: return
        val id = data.schemeSpecificPart?.toLongOrNull() ?: return
        val target = if (data.scheme == ITEM) ReminderTarget.Item(id) else ReminderTarget.Note(id)
        runAsync(context) { reminders ->
            when (intent.action) {
                ALARM -> reminders.onAlarm(target)
                DONE -> reminders.done(target)
                SNOOZE_10 -> reminders.snooze(target, 10)
                SNOOZE_60 -> reminders.snooze(target, 60)
                UNPIN -> reminders.setSticky(id, false)
            }
        }
    }

    companion object {
        const val ALARM = "ALARM"
        const val DONE = "DONE"
        const val SNOOZE_10 = "SNOOZE_10"
        const val SNOOZE_60 = "SNOOZE_60"
        const val UNPIN = "UNPIN"
        private const val NOTE = "reminder"
        private const val ITEM = "item"

        /** The data makes each PendingIntent different. */
        fun intent(context: Context, action: String, target: ReminderTarget): PendingIntent = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).setAction(action)
                .setData(Uri.parse((if (target is ReminderTarget.Item) ITEM else NOTE) + ":" + target.id)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

/** Android deletes the alarms at a restart. A clock change makes them incorrect. This receiver sets them again. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in ACTIONS) runAsync(context) { it.rescheduleAll() }
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}

private fun BroadcastReceiver.runAsync(context: Context, action: suspend (Reminders) -> Unit) {
    val container = (context.applicationContext as? NotepadApp)?.container ?: return
    val result = goAsync()
    container.ioScope.launch {
        try { action(container.reminders) } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("Reminders", "failed", e) } finally { result.finish() }
    }
}
