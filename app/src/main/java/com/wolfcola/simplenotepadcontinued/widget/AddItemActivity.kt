package com.wolfcola.simplenotepadcontinued.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wolfcola.simplenotepadcontinued.AppContainer
import com.wolfcola.simplenotepadcontinued.NotepadApp
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.ItemReminder
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import com.wolfcola.simplenotepadcontinued.data.canAddItem
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.reminder.QuickTime
import com.wolfcola.simplenotepadcontinued.ui.common.AppSheet
import com.wolfcola.simplenotepadcontinued.ui.common.formatWhen
import com.wolfcola.simplenotepadcontinued.ui.editor.DateTimeDialog
import com.wolfcola.simplenotepadcontinued.ui.editor.EditorNotes
import com.wolfcola.simplenotepadcontinued.ui.editor.ReminderWarnings
import com.wolfcola.simplenotepadcontinued.ui.editor.RepeatChips
import com.wolfcola.simplenotepadcontinued.ui.editor.quickLabel
import com.wolfcola.simplenotepadcontinued.ui.editor.rememberAskPermission
import com.wolfcola.simplenotepadcontinued.ui.theme.NotepadTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** "Add item" in the widget of a checklist. It shows one sheet on top of the home screen. */
class AddItemActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as NotepadApp).container
        val noteId = intent.data?.schemeSpecificPart?.substringAfter('/')?.toLongOrNull() ?: return finish()
        setContent {
            val s = container.settings.settings.collectAsStateWithLifecycle().value ?: return@setContent
            NotepadTheme(s.themeMode, s.pureBlack, s.dynamicColor, s.accentArgb) { AddItemSheet(container, noteId, ::finish) }
        }
    }

    companion object {
        /** The data makes each intent different. If not, Android uses one PendingIntent for all notes. */
        fun intent(context: Context, noteId: Long): Intent = Intent(context, AddItemActivity::class.java)
            .setData(Uri.parse("notepad:add/$noteId")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** Saves the item, then sets its alarm and updates the widgets. */
suspend fun AppContainer.addItem(noteId: Long, item: ItemContent): Boolean {
    val added = repository.addItem(noteId, item, aboveChecked = settings.settings.filterNotNull().first().checkedToBottom)
    if (added) {
        reminders.syncItems()
        widgets.updateAll()
    }
    return added
}

/** The text and the reminder of a new item. It stays open after "Add", so that the user can add more items. */
@Composable
fun AddItemSheet(container: AppContainer, noteId: Long, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notes = remember(container) { EditorNotes(container) }
    val askPermission = rememberAskPermission()
    var text by rememberSaveable { mutableStateOf("") }
    var quick by rememberSaveable { mutableStateOf<QuickTime?>(null) }
    var time by rememberSaveable { mutableStateOf<LocalDateTime?>(null) }
    var repeat by rememberSaveable { mutableStateOf(Repeat.NONE) }
    var days by rememberSaveable { mutableIntStateOf(0) }
    var custom by rememberSaveable { mutableStateOf(false) }
    var past by rememberSaveable { mutableStateOf(false) }
    var added by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    fun now(): LocalDateTime = notes.now().truncatedTo(ChronoUnit.MINUTES)
    fun select(q: QuickTime?, t: LocalDateTime?) {
        quick = q; time = t; past = false
        if (t == null) { repeat = Repeat.NONE; days = 0 } else askPermission()
    }
    fun refuse() {
        Toast.makeText(context, R.string.cannot_add_item, Toast.LENGTH_LONG).show()
        onDismiss()
    }
    fun add() {
        val item = text.trim()
        if (item.isEmpty() || busy) return
        // "In 1 hour" starts when the user adds the item, not when the user touches the time.
        val first = QuickTime.at(now()).firstOrNull { it.first == quick }?.second ?: time
        if (first != null && repeat == Repeat.NONE && first <= notes.now()) { past = true; return }
        val reminder = first?.let { ItemReminder(it.toString(), repeat, if (repeat == Repeat.WEEKLY) days else 0) }
        busy = true
        scope.launch {
            // The save must continue if the user closes the window.
            val ok = container.ioScope.async { container.addItem(noteId, ItemContent(item, reminder = reminder)) }.await()
            busy = false
            if (ok) { added = item; text = ""; select(null, null) } else refuse()
        }
    }

    // The widget can be old: the user can lock or delete the note a moment before.
    val title by produceState<String?>(null, noteId) {
        val note = container.repository.dao.note(noteId)
        if (note?.canAddItem == true) value = note.title else refuse()
    }
    val name = title ?: return

    AppSheet(if (name.isBlank()) stringResource(R.string.add_item) else stringResource(R.string.add_to, name), onDismiss, footer = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Text(
                added?.let { stringResource(R.string.item_added, it) }.orEmpty(), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Button(::add, enabled = text.isNotBlank() && !busy) { Text(stringResource(R.string.add)) }
        }
    }) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        OutlinedTextField(
            text, { text = it.take(NotesRepository.MAX_CHARS); if (it.isNotEmpty()) added = null },
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).focusRequester(focus),
            label = { Text(stringResource(R.string.new_item)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { add() },
        )
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            FilterChip(time == null, { select(null, null) }, { Text(stringResource(R.string.no_reminder)) })
            QuickTime.at(now()).forEach { (q, t) -> FilterChip(quick == q, { select(q, t) }, { Text(stringResource(quickLabel(q))) }) }
            val picked = time?.takeIf { quick == null }
            FilterChip(picked != null, { custom = true }, {
                Text(picked?.let { formatWhen(context, it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) } ?: stringResource(R.string.select_time))
            })
        }
        if (time != null) RepeatChips(repeat, days, { repeat = it; past = false }, { days = it })
        if (past) Text(
            stringResource(R.string.time_is_past), Modifier.padding(horizontal = 24.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
        )
        ReminderWarnings(notes, hasReminder = time != null, hasNotification = time != null)
    }
    if (custom) DateTimeDialog({ custom = false }) { select(null, it); custom = false }
}
