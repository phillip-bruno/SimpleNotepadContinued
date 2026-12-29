package com.wolfcola.simplenotepadcontinued.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidget
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.wolfcola.simplenotepadcontinued.NotepadApp
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.data.db.FolderWithCount
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.data.inView
import com.wolfcola.simplenotepadcontinued.data.ordered
import com.wolfcola.simplenotepadcontinued.ui.common.AppIcon
import com.wolfcola.simplenotepadcontinued.ui.common.AppIconButton
import com.wolfcola.simplenotepadcontinued.ui.common.AppListItem
import com.wolfcola.simplenotepadcontinued.ui.common.NotePalette
import com.wolfcola.simplenotepadcontinued.ui.list.noteTitle
import com.wolfcola.simplenotepadcontinued.ui.lock.LockScreen
import com.wolfcola.simplenotepadcontinued.ui.settings.Choice
import com.wolfcola.simplenotepadcontinued.ui.settings.Section
import com.wolfcola.simplenotepadcontinued.ui.settings.Toggle
import com.wolfcola.simplenotepadcontinued.ui.theme.NotepadTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Opens when the user adds a widget, and for "Settings" of a widget that exists. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as NotepadApp).container
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // If the user goes back, Android does not add the widget.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        val (id, widget) = container.widgets.widgetOf(appWidgetId) ?: return finish()
        lifecycleScope.launch {
            val initial = container.widgets.config(id)
            setContent {
                val s = container.settings.settings.collectAsStateWithLifecycle().value ?: return@setContent
                val notes by container.repository.notes.collectAsStateWithLifecycle(emptyList())
                val folders by container.repository.folders.collectAsStateWithLifecycle(emptyList())
                val closed = s.appLock && !container.lock.appOpen && container.lock.isAvailable()
                LaunchedEffect(s.hideInRecents, s.appLock) { setRecentsScreenshotEnabled(!s.hideInRecents && !s.appLock) }
                NotepadTheme(s.themeMode, s.pureBlack, s.dynamicColor, s.accentArgb) {
                    if (closed) Surface { LockScreen(container.lock, note = false) { container.lock.openApp() } } else
                    WidgetConfigScreen(widget, initial, notes.inView(NoteView.ACTIVE).ordered(s.sort, s.sortAscending), folders, ::finish) { config ->
                        lifecycleScope.launch {
                            container.widgets.save(id, widget, config)
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                            finish()
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetConfigScreen(
    widget: GlanceAppWidget,
    initial: WidgetConfig,
    notes: List<NoteListRow>,
    folders: List<FolderWithCount>,
    onCancel: () -> Unit,
    onSave: (WidgetConfig) -> Unit,
) {
    var saved by rememberSaveable { mutableStateOf(WidgetConfig.encode(initial)) }
    val config = remember(saved) { WidgetConfig.decode(saved) }
    fun set(c: WidgetConfig) { saved = WidgetConfig.encode(c) }
    var picking by rememberSaveable { mutableStateOf(widget is NoteWidget && initial.noteId == null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (picking) R.string.select_a_note else R.string.widget_settings)) },
                navigationIcon = { AppIconButton(R.drawable.ic_close, stringResource(R.string.cancel), onCancel) },
                actions = { if (!picking) TextButton({ onSave(config) }) { Text(stringResource(R.string.save)) } },
            )
        },
    ) { padding ->
        if (picking) LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (notes.isEmpty()) item { Text(stringResource(R.string.widget_make_note), Modifier.padding(16.dp)) }
            items(notes, key = { it.id }) { row ->
                AppListItem(
                    { Text(noteTitle(row)) }, Modifier.clickable { set(config.copy(noteId = row.id)); picking = false },
                    leading = { AppIcon(if (row.kind == NoteKind.NOTE) R.drawable.ic_notes else R.drawable.ic_checklist, null) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            val note = notes.firstOrNull { it.id == config.noteId }
            Preview(config, if (widget is NoteWidget) note?.let { noteTitle(it) } else null, note?.preview)
            if (widget is NoteWidget) AppListItem(
                { Text(stringResource(R.string.note_text)) }, Modifier.clickable { picking = true },
                supporting = { Text(note?.let { noteTitle(it) } ?: stringResource(R.string.select_a_note)) },
            )
            if (widget is ListWidget) Choice(
                stringResource(R.string.folder), listOf<Pair<Long?, String>>(null to stringResource(R.string.all)) + folders.map { it.folder.id to it.folder.name },
                config.folderId,
            ) { set(config.copy(folderId = it)) }
            Section(R.string.background)
            Backgrounds(config.background) { set(config.copy(background = it)) }
            Percent(R.string.opacity, config.opacity / 100f, 0f..1f, 19) { set(config.copy(opacity = (it * 100).roundToInt())) }
            Choice(
                stringResource(R.string.text_color),
                listOf(WidgetText.AUTO to R.string.automatic, WidgetText.WHITE to R.string.white, WidgetText.BLACK to R.string.black).map { it.first to stringResource(it.second) },
                config.textColor,
            ) { set(config.copy(textColor = it)) }
            if (widget !is NewNoteWidget) {
                Percent(R.string.text_size, config.textScale, 0.8f..2f, 11) { set(config.copy(textScale = (it * 10).roundToInt() / 10f)) }
                Toggle(R.string.show_title, null, config.showTitle) { set(config.copy(showTitle = it)) }
                if (widget is NoteWidget && note?.kind == NoteKind.CHECKLIST) Toggle(R.string.show_add_item, null, config.showAdd) { set(config.copy(showAdd = it)) }
            }
        }
    }
}

@Composable
private fun Preview(config: WidgetConfig, title: String?, text: String?) = Box(
    Modifier.fillMaxWidth().padding(16.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        .clip(RoundedCornerShape(16.dp)).background(config.backgroundColor()).padding(12.dp),
) {
    // A transparent widget can have white text on a white page. The outline shows its area.
    val color = if (config.opacity < 50) MaterialTheme.colorScheme.onSurface else config.contentColor()
    Column {
        val size = MaterialTheme.typography.bodyMedium.fontSize * config.textScale
        if (config.showTitle) Text(title ?: stringResource(R.string.notes), color = color, fontSize = size * 1.1f, fontWeight = FontWeight.Bold)
        Text(text?.ifBlank { null } ?: stringResource(R.string.widget_example), color = color, fontSize = size, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Percent(label: Int, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    val name = stringResource(label)
    val slider = remember { SliderState(value, steps = steps, trackRange = range) }
    slider.value = value
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("$name: ${(value * 100).roundToInt()}%")
        Slider(slider, modifier = Modifier.semantics { contentDescription = name }, onValueChange = onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Backgrounds(selected: Int, onSelect: (Int) -> Unit) = FlowRow(Modifier.padding(horizontal = 12.dp)) {
    WidgetConfig.BACKGROUNDS.forEach { value ->
        val name = stringResource(
            when (value) { WidgetConfig.BLACK -> R.string.black; WidgetConfig.WHITE -> R.string.white; else -> NotePalette[value].label },
        )
        val option = WidgetConfig(background = value)
        Box(Modifier.selectable(value == selected, role = Role.RadioButton) { onSelect(value) }.semantics { contentDescription = name }.padding(8.dp)) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(option.backgroundColor())
                    .border(if (value == selected) 3.dp else 1.dp, if (value == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
                androidx.compose.ui.Alignment.Center,
            ) { if (value == selected) AppIcon(R.drawable.ic_check, null, tint = option.contentColor()) }
        }
    }
}
