package com.wolfcola.simplenotepadcontinued.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.CheckboxDefaults
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.wolfcola.simplenotepadcontinued.NotepadApp
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.FolderFilter
import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.data.db.ChecklistItemEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.data.canAddItem
import com.wolfcola.simplenotepadcontinued.data.inFolder
import com.wolfcola.simplenotepadcontinued.data.inView
import com.wolfcola.simplenotepadcontinued.data.ordered
import com.wolfcola.simplenotepadcontinued.data.toContent
import com.wolfcola.simplenotepadcontinued.reminder.next
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest
import com.wolfcola.simplenotepadcontinued.ui.common.formatWhen
import com.wolfcola.simplenotepadcontinued.ui.editor.repeatLabel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull

/** RemoteViews have a limit for memory. Longer notes show their start, and a touch opens the full note. */
private const val MAX_ROWS = 200

class NoteWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val dao = (context.applicationContext as NotepadApp).container.repository.dao
        provideContent {
            val config = WidgetConfig.decode(currentState<Preferences>()[WidgetConfig.KEY])
            val noteId = config.noteId ?: 0
            val data by remember(noteId) {
                combine(dao.observeNote(noteId), dao.observeItems(noteId)) { note, items -> NoteWidgetData(note, items) }
            }.collectAsState(null)
            data?.let { NoteWidgetContent(config, it) }
        }
    }
}

data class NoteWidgetData(val note: NoteEntity?, val items: List<ChecklistItemEntity>)

@Composable
fun NoteWidgetContent(config: WidgetConfig, data: NoteWidgetData) {
    val context = LocalContext.current
    val note = data.note?.takeIf { it.trashedAt == null }
    if (note == null) return Frame(config) { Label(config, context.getString(R.string.widget_no_note), bold = false) }
    val open = actionStartActivity(LaunchRequest.openNote(context, note.id))
    Frame(config, GlanceModifier.clickable(open)) {
        Column(GlanceModifier.fillMaxSize()) {
            if (config.showTitle && note.title.isNotBlank()) {
                Box(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp).clickable(open)) { Label(config, note.title, bold = true, maxLines = 2) }
            }
            when {
                note.locked -> Label(config, context.getString(R.string.locked_note), bold = false)
                note.kind == NoteKind.CHECKLIST -> {
                    LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        items(data.items.take(MAX_ROWS), itemId = { it.id }) { item -> CheckRow(config, item, enabled = !note.readOnly) }
                    }
                    // Not in the list, so that it is also visible when the list is long.
                    if (config.showAdd && note.canAddItem) AddRow(config, note.id)
                }
                else -> LazyColumn(GlanceModifier.fillMaxSize()) {
                    items(note.body.lineSequence().take(MAX_ROWS).map { it.take(1_000) }.toList()) { line ->
                        Box(GlanceModifier.fillMaxWidth().clickable(open)) { Label(config, line.ifEmpty { " " }, bold = false) }
                    }
                }
            }
        }
    }
}

/** Android does not permit a text field in a widget. Thus this opens a small window. */
@Composable
private fun AddRow(config: WidgetConfig, noteId: Long) {
    val context = LocalContext.current
    Row(
        GlanceModifier.fillMaxWidth().height(44.dp).clickable(actionStartActivity(AddItemActivity.intent(context, noteId))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(ImageProvider(R.drawable.ic_add), null, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(ColorProvider(config.contentColor())))
        Box(GlanceModifier.padding(start = 8.dp)) { Label(config, context.getString(R.string.add_item), bold = false, maxLines = 1) }
    }
}

/**
 * The next time of the reminder of an item, or null if it will not ring. A past time is not shown,
 * because Android does not update the widget at midnight and "Today" would become incorrect.
 */
private fun reminderText(context: Context, item: ChecklistItemEntity): String? {
    val reminder = item.toContent().reminder ?: return null
    val repeats = reminder.repeat != Repeat.NONE
    if (item.checked && !repeats) return null
    val time = formatWhen(context, reminder.next() ?: return null)
    return if (repeats) time + " · " + context.getString(repeatLabel(reminder.repeat)) else time
}

@Composable
private fun CheckRow(config: WidgetConfig, item: ChecklistItemEntity, enabled: Boolean) {
    val reminder = reminderText(LocalContext.current, item) ?: return CheckLine(config, item, enabled)
    Column(GlanceModifier.fillMaxWidth()) {
        CheckLine(config, item, enabled)
        Text(
            reminder, GlanceModifier.padding(start = 32.dp, bottom = 4.dp), maxLines = 1,
            style = TextStyle(ColorProvider(config.contentColor().copy(alpha = 0.7f)), (12 * config.textScale).sp),
        )
    }
}

@Composable
private fun CheckLine(config: WidgetConfig, item: ChecklistItemEntity, enabled: Boolean) {
    val color = config.contentColor()
    CheckBox(
        checked = item.checked,
        onCheckedChange = if (enabled) actionRunCallback<ToggleItem>(actionParametersOf(ToggleItem.ITEM to item.id, ToggleItem.CHECKED to !item.checked)) else null,
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp),
        text = item.text,
        style = TextStyle(
            ColorProvider(if (item.checked) color.copy(alpha = 0.7f) else color), (15 * config.textScale).sp,
            textDecoration = if (item.checked || item.struck) TextDecoration.LineThrough else TextDecoration.None,
        ),
        colors = CheckboxDefaults.colors(color, color),
    )
}

/** Ticks a checkbox from the home screen. The new state is in the action, thus a double touch is safe. */
class ToggleItem : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val item = parameters[ITEM] ?: return
        val container = (context.applicationContext as NotepadApp).container
        container.repository.dao.setChecked(item, parameters[CHECKED] ?: return)
        container.widgets.updateAll()
    }

    companion object {
        val ITEM = ActionParameters.Key<Long>("item")
        val CHECKED = ActionParameters.Key<Boolean>("checked")
    }
}

/** All notes, or the notes of one folder. */
class ListWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as NotepadApp).container
        val source = flow {
            emitAll(combine(container.repository.notes, container.repository.folders, container.settings.settings.filterNotNull()) { rows, folders, s ->
                Triple(rows.inView(NoteView.ACTIVE).ordered(s.sort, s.sortAscending), folders, s)
            })
        }
        provideContent {
            val config = WidgetConfig.decode(currentState<Preferences>()[WidgetConfig.KEY])
            val data by remember { source }.collectAsState(null)
            data?.let { (rows, folders) ->
                val folder = folders.firstOrNull { it.folder.id == config.folderId }?.folder
                ListWidgetContent(
                    config, folder?.name ?: LocalContext.current.getString(R.string.notes), folder?.id,
                    rows.inFolder(folder?.let { FolderFilter.One(it.id) } ?: FolderFilter.All),
                )
            }
        }
    }
}

@Composable
fun ListWidgetContent(config: WidgetConfig, title: String, folderId: Long?, rows: List<NoteListRow>) {
    val context = LocalContext.current
    Frame(config) {
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.defaultWeight()) { if (config.showTitle) Label(config, title, bold = true, maxLines = 1) }
                NewButton(config, R.drawable.ic_checklist, R.string.new_checklist, NoteKind.CHECKLIST, folderId)
                NewButton(config, R.drawable.ic_edit, R.string.new_note, NoteKind.NOTE, folderId)
            }
            if (rows.isEmpty()) Label(config, context.getString(R.string.widget_empty), bold = false)
            LazyColumn(GlanceModifier.fillMaxSize()) {
                items(rows.take(MAX_ROWS), itemId = { it.id }) { row ->
                    val name = row.title.ifBlank {
                        if (row.locked) context.getString(R.string.locked_note)
                        else row.preview.lineSequence().firstOrNull { it.isNotBlank() } ?: context.getString(R.string.untitled)
                    }
                    val count = if (row.kind == NoteKind.CHECKLIST && !row.locked && row.itemCount > 0) "  ${row.checkedCount}/${row.itemCount}" else ""
                    Box(GlanceModifier.fillMaxWidth().height(40.dp).clickable(actionStartActivity(LaunchRequest.openNote(context, row.id))), Alignment.CenterStart) {
                        Label(config, name + count, bold = false, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Two buttons: new checklist and new note. */
class NewNoteWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
        val config = WidgetConfig.decode(currentState<Preferences>()[WidgetConfig.KEY])
        Row(
            GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(24.dp).background(config.backgroundColor()),
            Alignment.CenterHorizontally, Alignment.CenterVertically,
        ) {
            NewButton(config, R.drawable.ic_checklist, R.string.new_checklist, NoteKind.CHECKLIST, null)
            NewButton(config, R.drawable.ic_edit, R.string.new_note, NoteKind.NOTE, null)
        }
    }
}

@Composable
private fun NewButton(config: WidgetConfig, icon: Int, label: Int, kind: NoteKind, folderId: Long?) {
    val context = LocalContext.current
    val description = context.getString(label)
    Box(
        GlanceModifier.size(48.dp).clickable(actionStartActivity(LaunchRequest.newNote(context, kind, folderId))).semantics { contentDescription = description },
        Alignment.Center,
    ) { Image(ImageProvider(icon), null, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(ColorProvider(config.contentColor()))) }
}

@Composable
private fun Frame(config: WidgetConfig, modifier: GlanceModifier = GlanceModifier, content: @Composable () -> Unit) = Box(
    modifier.fillMaxSize().appWidgetBackground().cornerRadius(16.dp).background(config.backgroundColor()).padding(12.dp), content = content,
)

@Composable
private fun Label(config: WidgetConfig, text: String, bold: Boolean, maxLines: Int = Int.MAX_VALUE) = Text(
    text, maxLines = maxLines,
    style = TextStyle(
        ColorProvider(config.contentColor()), ((if (bold) 16 else 15) * config.textScale).sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    ),
)

private fun GlanceModifier.background(color: Color) = background(ColorProvider(color))

class NoteWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = NoteWidget() }
class ListWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = ListWidget() }
class NewNoteWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = NewNoteWidget() }
