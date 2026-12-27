package com.wolfcola.simplenotepadcontinued.ui.editor

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.db.NoteVersionEntity
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.data.db.SnippetEntity
import com.wolfcola.simplenotepadcontinued.reminder.calendarIntent
import com.wolfcola.simplenotepadcontinued.ui.common.AppDialog
import com.wolfcola.simplenotepadcontinued.ui.common.AppIcon
import com.wolfcola.simplenotepadcontinued.ui.common.AppIconButton
import com.wolfcola.simplenotepadcontinued.ui.common.AppListItem
import com.wolfcola.simplenotepadcontinued.ui.common.AppSheet
import com.wolfcola.simplenotepadcontinued.ui.common.TextDialog
import com.wolfcola.simplenotepadcontinued.ui.common.formatWhen
import com.wolfcola.simplenotepadcontinued.ui.list.SheetRow
import com.wolfcola.simplenotepadcontinued.ui.settings.Toggle
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

fun repeatLabel(repeat: Repeat): Int = when (repeat) {
    Repeat.NONE -> R.string.repeat_none
    Repeat.DAILY -> R.string.repeat_daily
    Repeat.WEEKLY -> R.string.repeat_weekly
    Repeat.MONTHLY -> R.string.repeat_monthly
    Repeat.YEARLY -> R.string.repeat_yearly
}

/** Preset times, a custom time, repeat, the status bar and the calendar. */
@Composable
fun ReminderSheet(vm: EditorViewModel, notes: EditorNotes, settings: AppSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val current by notes.reminder(vm.noteId).collectAsStateWithLifecycle(null)
    var picked by rememberSaveable { mutableStateOf<Repeat?>(null) }
    var custom by rememberSaveable { mutableStateOf(false) }
    val repeat = picked ?: current?.repeat ?: Repeat.NONE
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun askPermission() {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // The user can come back from the permission window or from the settings of the phone.
    var allowed by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        notes.refreshNotifications()
    }
    fun set(time: LocalDateTime, r: Repeat = repeat) { askPermission(); notes.setReminder(vm.noteId, time, r) }

    AppSheet(stringResource(R.string.reminder), onDismiss) {
        val r = current
        val at = r?.let { it.snoozedUntil ?: it.nextAt }
        if (r != null) AppListItem(
            headline = { Text(at?.let { formatWhen(context, it) } ?: stringResource(R.string.reminder_done)) },
            supporting = { Text(stringResource(repeatLabel(r.repeat))) },
            leading = { AppIcon(R.drawable.ic_alarm, null, tint = MaterialTheme.colorScheme.primary) },
            trailing = { AppIconButton(R.drawable.ic_delete, stringResource(R.string.remove_reminder), { notes.removeReminder(vm.noteId) }) },
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), Arrangement.spacedBy(8.dp)) {
            Repeat.entries.forEach { option ->
                FilterChip(repeat == option, {
                    picked = option
                    if (r != null) set(LocalDateTime.parse(r.firstLocal), option)
                }, { Text(stringResource(repeatLabel(option))) })
            }
        }
        val now = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)
        SheetRow(stringResource(R.string.in_30_minutes), R.drawable.ic_schedule) { set(now.plusMinutes(30)); onDismiss() }
        SheetRow(stringResource(R.string.in_1_hour), R.drawable.ic_schedule) { set(now.plusHours(1)); onDismiss() }
        SheetRow(stringResource(R.string.in_6_hours), R.drawable.ic_schedule) { set(now.plusHours(6)); onDismiss() }
        SheetRow(stringResource(R.string.tomorrow_morning), R.drawable.ic_light_mode) { set(now.toLocalDate().plusDays(1).atTime(9, 0)); onDismiss() }
        SheetRow(stringResource(R.string.select_time), R.drawable.ic_calendar_month) { custom = true }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Toggle(R.string.show_in_status_bar, null, vm.noteId in settings.stickyNotes) { on -> if (on) askPermission(); notes.setSticky(vm.noteId, on) }
        SheetRow(stringResource(R.string.add_to_calendar), R.drawable.ic_calendar_month) {
            val c = vm.content()
            runCatching { context.startActivity(calendarIntent(c.title.ifBlank { c.body.lineSequence().firstOrNull().orEmpty() }, c.toPlainText(false), at)) }
            onDismiss()
        }
        // Without these permissions the reminder is late or does not show. The user must know this.
        val settingsUri = Uri.parse("package:${context.packageName}")
        if ((r != null || vm.noteId in settings.stickyNotes) && !allowed) WarningRow(R.string.notifications_off) {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
        if (r != null && !notes.exactAlarms()) WarningRow(R.string.alarms_not_exact) {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, settingsUri))
        }
    }
    if (custom) DateTimeDialog({ custom = false }) { set(it); custom = false; onDismiss() }
}

@Composable
fun WarningRow(text: Int, onClick: () -> Unit) = AppListItem(
    headline = { Text(stringResource(text)) },
    modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    leading = { AppIcon(R.drawable.ic_warning, null, tint = MaterialTheme.colorScheme.error) },
)

/** First the date, then the time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeDialog(onDismiss: () -> Unit, onSelect: (LocalDateTime) -> Unit) {
    var date by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val today = LocalDate.now()
    val d = date
    if (d == null) {
        // The date picker uses UTC for all dates.
        val state = rememberDatePickerState(initialSelectedDateMillis = today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismiss,
            confirmButton = {
                TextButton({ state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } }) { Text(stringResource(R.string.next)) }
            },
            dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
    } else {
        val start = LocalTime.now().plusHours(1)
        val state = rememberTimePickerState(start.hour, 0, DateFormat.is24HourFormat(LocalContext.current))
        val selected = d.atTime(state.hour, state.minute)
        AppDialog(
            stringResource(R.string.select_time), onDismiss, stringResource(R.string.save), { onSelect(selected) },
            confirmEnabled = selected > LocalDateTime.now(),
        ) { TimePicker(state, Modifier.verticalScroll(rememberScrollState())) }
    }
}

/** The last versions of the note. */
@Composable
fun VersionsSheet(vm: EditorViewModel, notes: EditorNotes, onDismiss: () -> Unit) = AppSheet(stringResource(R.string.versions), onDismiss) {
    val context = LocalContext.current
    val versions by notes.versions(vm.noteId).collectAsStateWithLifecycle(emptyList())
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    if (versions.isEmpty()) Text(stringResource(R.string.no_versions), Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    versions.forEach { v ->
        AppListItem(
            headline = { Text(formatWhen(context, v.savedAt)) },
            modifier = Modifier.clickable(role = Role.Button) { open = v.id },
            supporting = { Text(notes.versionText(v), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            leading = { AppIcon(R.drawable.ic_history, null) },
        )
    }
    versions.firstOrNull { it.id == open }?.let { v: NoteVersionEntity ->
        AppDialog(formatWhen(context, v.savedAt), { open = null }, stringResource(R.string.restore_version), { vm.restoreVersion(v); onDismiss() }) {
            Text(notes.versionText(v), Modifier.verticalScroll(rememberScrollState()))
        }
    }
}

/** Texts that the user writes frequently, and the date and time. */
@Composable
fun SnippetsSheet(vm: EditorViewModel, notes: EditorNotes, onDismiss: () -> Unit) = AppSheet(stringResource(R.string.frequent_texts), onDismiss) {
    val snippets by notes.snippets.collectAsStateWithLifecycle(emptyList())
    var edit by rememberSaveable { mutableStateOf<Long?>(null) }
    if (snippets.isEmpty()) Text(stringResource(R.string.no_frequent_texts), Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    snippets.forEach { s ->
        AppListItem(
            headline = { Text(s.text, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.clickable(role = Role.Button) { vm.insert(s.text); onDismiss() },
            trailing = {
                Row {
                    AppIconButton(R.drawable.ic_edit, stringResource(R.string.edit), { edit = s.id })
                    AppIconButton(R.drawable.ic_delete, stringResource(R.string.delete), { notes.deleteSnippet(s.id) })
                }
            },
        )
    }
    SheetRow(stringResource(R.string.new_frequent_text), R.drawable.ic_add) { edit = 0 }
    edit?.let { id ->
        val old = snippets.firstOrNull { it.id == id }
        TextDialog(
            stringResource(if (old == null) R.string.new_frequent_text else R.string.edit), old?.text.orEmpty(), stringResource(R.string.save), { edit = null }, singleLine = false,
        ) { text -> notes.putSnippet(old?.copy(text = text) ?: SnippetEntity(text = text, position = snippets.size)); edit = null }
    }
}

fun nowText(context: android.content.Context): String {
    val now = java.util.Date.from(LocalDateTime.now().atZone(ZoneId.systemDefault()).toInstant())
    return DateFormat.getMediumDateFormat(context).format(now) + " " + DateFormat.getTimeFormat(context).format(now)
}
