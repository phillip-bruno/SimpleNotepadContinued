package com.wolfcola.simplenotepadcontinued.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.text.SearchText
import com.wolfcola.simplenotepadcontinued.ui.common.AppIconButton
import com.wolfcola.simplenotepadcontinued.ui.common.AppMenu
import com.wolfcola.simplenotepadcontinued.ui.common.AppSheet
import com.wolfcola.simplenotepadcontinued.ui.common.ColorPicker
import com.wolfcola.simplenotepadcontinued.ui.common.MenuItem
import com.wolfcola.simplenotepadcontinued.ui.common.noteColor
import com.wolfcola.simplenotepadcontinued.ui.list.FolderSheet
import com.wolfcola.simplenotepadcontinued.ui.list.SheetRow
import com.wolfcola.simplenotepadcontinued.ui.list.noteTitle

private enum class EditorSheet { COLOR, FOLDER, SORT, MOVE_ITEM }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: EditorViewModel, notes: EditorNotes, settings: AppSettings, initialFind: String, onBack: () -> Unit) {
    LaunchedEffect(vm) { vm.load() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.onStart() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onStop() }
    LaunchedEffect(vm.missing) { if (vm.missing) onBack() }

    val note by vm.note.collectAsStateWithLifecycle()
    val folders by notes.folders.collectAsStateWithLifecycle(emptyList())
    var menu by remember { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<EditorSheet?>(null) }
    var movingKey by remember { mutableStateOf<Long?>(null) }
    var finding by rememberSaveable { mutableStateOf(initialFind.isNotBlank()) }
    var find by rememberSaveable { mutableStateOf(initialFind) }
    var filter by rememberSaveable { mutableStateOf("") }
    var filtering by rememberSaveable { mutableStateOf(false) }
    val entity = note
    val editable = entity != null && !entity.readOnly && entity.trashedAt == null
    val isChecklist = vm.kind == NoteKind.CHECKLIST

    BackHandler(finding) { finding = false; find = "" }
    BackHandler(filtering) { filtering = false; filter = "" }

    // A new note opens the keyboard. An existing note does not, so that a touch does not change it.
    val titleFocus = remember { FocusRequester() }
    val bodyFocus = remember { FocusRequester() }
    LaunchedEffect(vm.loaded) {
        if (vm.loaded && editable && vm.content().isBlank) {
            if (isChecklist) { if (vm.rows.isEmpty()) vm.addRow() } else bodyFocus.requestFocus()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { AppIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), onBack) },
                actions = {
                    if (editable) {
                        AppIconButton(R.drawable.ic_undo, stringResource(R.string.undo), vm::undo, enabled = vm.canUndo)
                        AppIconButton(R.drawable.ic_redo, stringResource(R.string.redo), vm::redo, enabled = vm.canRedo)
                    }
                    AppIconButton(R.drawable.ic_search, stringResource(R.string.find_in_note), { finding = !finding; if (!finding) find = "" })
                    Box {
                        AppIconButton(R.drawable.ic_more_vert, stringResource(R.string.more), { menu = true })
                        AppMenu(menu, { menu = false }) {
                            @Composable
                            fun entry(text: Int, icon: Int, action: () -> Unit) = MenuItem(stringResource(text), icon) { menu = false; action() }
                            entry(if (entity?.pinned == true) R.string.unpin else R.string.pin, R.drawable.ic_push_pin) { notes.setPinned(vm.noteId, entity?.pinned != true) }
                            entry(R.string.color, R.drawable.ic_palette) { sheet = EditorSheet.COLOR }
                            if (settings.foldersEnabled) entry(R.string.move_to_folder, R.drawable.ic_drive_file_move) { sheet = EditorSheet.FOLDER }
                            entry(R.string.add_shortcut, R.drawable.ic_add_to_home_screen) { notes.pinShortcut(vm.noteId, vm.title.text.toString(), vm.kind) }
                            if (editable) entry(if (isChecklist) R.string.to_note else R.string.to_checklist, if (isChecklist) R.drawable.ic_notes else R.drawable.ic_checklist) { vm.convert() }
                            if (isChecklist) {
                                HorizontalDivider()
                                entry(R.string.filter_items, R.drawable.ic_filter_list) { filtering = true }
                                if (editable) {
                                    entry(R.string.sort_items, R.drawable.ic_sort) { sheet = EditorSheet.SORT }
                                    entry(R.string.check_all, R.drawable.ic_done_all) { vm.setAllChecked(true) }
                                    entry(R.string.uncheck_all, R.drawable.ic_remove_done) { vm.setAllChecked(false) }
                                    entry(R.string.invert_checks, R.drawable.ic_swap_vert) { vm.invertChecked() }
                                    entry(R.string.delete_checked, R.drawable.ic_delete) { vm.removeChecked() }
                                }
                            }
                            HorizontalDivider()
                            if (entity?.trashedAt != null) entry(R.string.restore, R.drawable.ic_restore_from_trash) { notes.restore(vm.noteId) }
                            else {
                                entry(R.string.archive_action, R.drawable.ic_archive) { notes.archive(vm.noteId); onBack() }
                                entry(R.string.delete, R.drawable.ic_delete) { notes.trash(vm.noteId); onBack() }
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            if (!vm.loaded || entity == null) return@Column
            val style = noteTextStyle(settings)
            val words = SearchText.words(find)
            val mark = SpanStyle(background = MaterialTheme.colorScheme.primary, color = MaterialTheme.colorScheme.onPrimary)
            val highlight = if (words.isEmpty()) null else OutputTransformation {
                SearchText.findAll(asCharSequence().toString(), listOf(SearchText.normalize(find.trim()))).forEach { addStyle(mark, it.first, it.last + 1) }
            }
            val scroll = rememberScrollState()
            var layout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }

            if (filtering) BarField(filter, { filter = it }, stringResource(R.string.filter_items)) { filtering = false; filter = "" }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                val titleField: @Composable () -> Unit = {
                    TitleField(vm, editable, style, noteColor(entity.color, MaterialTheme.colorScheme.onSurface), highlight, titleFocus)
                }
                if (isChecklist) {
                    ChecklistEditor(
                        vm, editable, filter, settings.newItemButton, style, highlight, PaddingValues(bottom = 48.dp),
                        onMoveToOther = { movingKey = it.key; sheet = EditorSheet.MOVE_ITEM },
                    ) { titleField() }
                } else Column(Modifier.fillMaxSize()) {
                    titleField()
                    BodyField(vm, editable, style, highlight, settings.ruledLines, scroll, bodyFocus, Modifier.weight(1f)) { layout = it }
                }
            }
            if (finding) FindBar(vm, find, { find = it }, scroll, { layout?.invoke() }) { finding = false; find = "" }
        }
    }

    val close = { sheet = null }
    when (sheet) {
        EditorSheet.COLOR -> AppSheet(stringResource(R.string.color), close) {
            ColorPicker(entity?.color, { notes.setColor(vm.noteId, it); close() }, Modifier.padding(horizontal = 16.dp))
        }
        EditorSheet.FOLDER -> FolderSheet(folders.map { it.folder }, entity?.folderId, close, notes::addFolder) { notes.setFolder(vm.noteId, it); close() }
        EditorSheet.SORT -> AppSheet(stringResource(R.string.sort_items), close) {
            SheetRow(stringResource(R.string.by_priority), R.drawable.ic_flag) { vm.sortRows(ItemOrder.PRIORITY); close() }
            SheetRow(stringResource(R.string.by_text), R.drawable.ic_sort) { vm.sortRows(ItemOrder.TEXT); close() }
            SheetRow(stringResource(R.string.checked_last), R.drawable.ic_check_box) { vm.sortRows(ItemOrder.CHECKED_LAST); close() }
        }
        EditorSheet.MOVE_ITEM -> AppSheet(stringResource(R.string.move_to_checklist), close) {
            val others by notes.checklists(vm.noteId).collectAsStateWithLifecycle(emptyList())
            if (others.isEmpty()) Text(stringResource(R.string.no_other_checklist), Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            others.forEach { other ->
                SheetRow(noteTitle(other), R.drawable.ic_checklist) {
                    vm.rows.firstOrNull { it.key == movingKey }?.let { vm.moveRowTo(it, other.id) }
                    close()
                }
            }
        }
        null -> Unit
    }
}

@Composable
private fun TitleField(vm: EditorViewModel, editable: Boolean, style: TextStyle, color: Color, highlight: OutputTransformation?, focus: FocusRequester) {
    val label = stringResource(R.string.title)
    Column {
        BasicTextField(
            vm.title,
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).focusRequester(focus).semantics { contentDescription = label },
            readOnly = !editable,
            textStyle = style.copy(color = color, fontSize = style.fontSize * 1.3f, lineHeight = style.lineHeight * 1.3f, fontWeight = FontWeight.Medium),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 3),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            outputTransformation = highlight,
            decorator = { inner -> Box { if (vm.title.text.isEmpty()) Placeholder(label, style, 1.3f); inner() } },
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun Placeholder(text: String, style: TextStyle, scale: Float = 1f) = Text(
    text, Modifier.semantics { contentDescription = "" },
    color = MaterialTheme.colorScheme.onSurfaceVariant, style = style.copy(fontSize = style.fontSize * scale, lineHeight = style.lineHeight * scale),
)

@Composable
private fun BodyField(
    vm: EditorViewModel,
    editable: Boolean,
    style: TextStyle,
    highlight: OutputTransformation?,
    ruled: Boolean,
    scroll: ScrollState,
    focus: FocusRequester,
    modifier: Modifier,
    onLayout: (() -> TextLayoutResult?) -> Unit,
) {
    val label = stringResource(R.string.note_text)
    val line = MaterialTheme.colorScheme.outlineVariant
    var layout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    BasicTextField(
        vm.body,
        modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus).semantics { contentDescription = label }
            .drawBehind {
                val text = layout?.invoke()
                if (!ruled || text == null) return@drawBehind
                // Lines continue to the end of the page, as on paper.
                val height = text.multiParagraph.getLineHeight(0)
                val top = 12.dp.toPx() - scroll.value
                var y = top
                var i = 0
                while (y < size.height) {
                    y = if (i < text.lineCount) top + text.getLineBottom(i) else y + height
                    i++
                    if (y > 0) drawLine(line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                }
            },
        readOnly = !editable,
        textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        lineLimits = TextFieldLineLimits.MultiLine(),
        onTextLayout = { layout = it; onLayout(it) },
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        outputTransformation = highlight,
        decorator = { inner ->
            Box(Modifier.fillMaxSize().padding(vertical = 12.dp)) { if (vm.body.text.isEmpty()) Placeholder(label, style); inner() }
        },
        scrollState = scroll,
    )
}

@Composable
private fun BarField(value: String, onValue: (String) -> Unit, hint: String, modifier: Modifier = Modifier, onClose: () -> Unit) =
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextField(
            value, onValue, Modifier.weight(1f), singleLine = true, placeholder = { Text(hint) },
            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
        )
        AppIconButton(R.drawable.ic_close, stringResource(R.string.close), onClose)
    }

/** Find in the open note, with previous, next and a counter. */
@Composable
private fun FindBar(vm: EditorViewModel, find: String, onFind: (String) -> Unit, scroll: ScrollState, layout: () -> TextLayoutResult?, onClose: () -> Unit) {
    var current by remember(find) { mutableIntStateOf(0) }
    val word = SearchText.normalize(find.trim())
    val isNote = vm.kind == NoteKind.NOTE
    val hits = if (word.isEmpty() || !isNote) emptyList() else SearchText.findAll(vm.body.text.toString(), listOf(word))
    val total = if (isNote) hits.size else if (word.isEmpty()) 0 else vm.rows.sumOf { SearchText.findAll(it.text.text.toString(), listOf(word)).size }
    LaunchedEffect(current, word, hits.size) {
        val hit = hits.getOrNull(current) ?: return@LaunchedEffect
        val text = layout() ?: return@LaunchedEffect
        if (hit.first <= text.layoutInput.text.length) {
            val top = text.getLineTop(text.getLineForOffset(hit.first))
            scroll.animateScrollTo((top - scroll.viewportSize / 3).toInt().coerceAtLeast(0))
        }
    }
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        BarField(find, onFind, stringResource(R.string.find_in_note), onClose = onClose)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isNote && total > 0) stringResource(R.string.find_position, current.coerceAtMost(total - 1) + 1, total)
                else androidx.compose.ui.res.pluralStringResource(R.plurals.matches, total, total),
                Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (isNote) {
                AppIconButton(R.drawable.ic_keyboard_arrow_up, stringResource(R.string.previous), { current = (current - 1 + total) % total }, enabled = total > 1)
                AppIconButton(R.drawable.ic_keyboard_arrow_down, stringResource(R.string.next), { current = (current + 1) % total }, enabled = total > 1)
            }
        }
    }
}
