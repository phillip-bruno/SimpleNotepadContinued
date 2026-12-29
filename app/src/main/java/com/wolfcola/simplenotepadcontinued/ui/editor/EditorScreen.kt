package com.wolfcola.simplenotepadcontinued.ui.editor

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.speech.RecognizerIntent
import android.view.Window
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.wolfcola.simplenotepadcontinued.text.TextCounts
import com.wolfcola.simplenotepadcontinued.transfer.NotePrinter
import com.wolfcola.simplenotepadcontinued.ui.lock.LockScreen
import kotlinx.coroutines.launch
import java.io.File
import java.util.WeakHashMap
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
import androidx.compose.foundation.text.input.InputTransformation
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
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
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

private const val MAX_TITLE = 1_000

private enum class EditorSheet { COLOR, FOLDER, SORT, MOVE_ITEM, REMINDER, ITEM_REMINDER, VERSIONS, SNIPPETS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: EditorViewModel, notes: EditorNotes, settings: AppSettings, initialFind: String, onBack: () -> Unit) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onStop() }
    LaunchedEffect(vm.missing) { if (vm.missing) onBack() }

    val note by vm.note.collectAsStateWithLifecycle()
    val folders by notes.folders.collectAsStateWithLifecycle(emptyList())
    var menu by remember { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<EditorSheet?>(null) }
    var itemKey by rememberSaveable { mutableStateOf<Long?>(null) }
    var finding by rememberSaveable { mutableStateOf(initialFind.isNotBlank()) }
    var find by rememberSaveable { mutableStateOf(initialFind) }
    val terms = remember(find, initialFind) { searchTerms(find, initialFind) }
    var filter by rememberSaveable { mutableStateOf("") }
    var filtering by rememberSaveable { mutableStateOf(false) }
    val entity = note
    val context = LocalContext.current
    val hidden = entity?.locked == true && vm.noteId !in notes.lock.openNotes
    // The text of a locked note stays in the database until the user opens the lock.
    LaunchedEffect(entity != null, hidden) { if (entity != null && !hidden) vm.load() }
    if (entity?.locked == true) SecureWindow()

    fun say(text: Int) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun <T> open(launcher: ActivityResultLauncher<T>, input: T) {
        notes.lock.expectReturn()
        try { launcher.launch(input) } catch (_: ActivityNotFoundException) { say(R.string.no_app) }
    }
    LaunchedEffect(vm.tooLong) { if (vm.tooLong) { say(R.string.too_long); vm.tooLong = false } }
    val main = rememberCoroutineScope()
    val addPictures = { uris: List<Uri>, camera: File? -> notes.addPictures(vm.noteId, uris, camera) { main.launch { say(R.string.picture_failed) } } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { if (it.isNotEmpty()) addPictures(it, null) }
    var cameraFile by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        cameraFile?.let(::File)?.let { file -> if (ok) addPictures(listOf(fileUri(context, file)), file) else file.delete() }
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(vm::insert)
    }
    val attachments by notes.attachments(vm.noteId).collectAsStateWithLifecycle(emptyList())
    var insert by remember { mutableStateOf(false) }
    var tools by remember { mutableStateOf(false) }

    if (hidden) {
        Scaffold(topBar = { TopAppBar({}, navigationIcon = { AppIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), onBack) }) }) { padding ->
            LockScreen(notes.lock, note = true, Modifier.padding(padding)) { notes.lock.openNote(vm.noteId) }
        }
        return
    }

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
                    if (editable) Box {
                        AppIconButton(R.drawable.ic_add_box, stringResource(R.string.insert), { insert = true })
                        AppMenu(insert, { insert = false }) {
                            @Composable
                            fun entry(text: Int, icon: Int, action: () -> Unit) = MenuItem(stringResource(text), icon) { insert = false; action() }
                            entry(R.string.from_gallery, R.drawable.ic_image) { open(gallery, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            entry(R.string.from_camera, R.drawable.ic_photo_camera) {
                                val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "${System.currentTimeMillis()}.jpg")
                                cameraFile = file.path
                                open(camera, fileUri(context, file))
                            }
                            entry(R.string.voice_input, R.drawable.ic_mic) {
                                open(voice, Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
                            }
                            entry(R.string.frequent_text, R.drawable.ic_content_paste) { sheet = EditorSheet.SNIPPETS }
                            entry(R.string.date_and_time, R.drawable.ic_schedule) { vm.insert(nowText(context)) }
                        }
                    }
                    if (isChecklist) Box {
                        AppIconButton(R.drawable.ic_tune, stringResource(R.string.checklist_tools), { tools = true })
                        AppMenu(tools, { tools = false }) {
                            @Composable
                            fun entry(text: Int, icon: Int, action: () -> Unit) = MenuItem(stringResource(text), icon) { tools = false; action() }
                            entry(R.string.filter_items, R.drawable.ic_filter_list) { filtering = true }
                            if (editable) {
                                entry(R.string.sort_items, R.drawable.ic_sort) { sheet = EditorSheet.SORT }
                                entry(R.string.check_all, R.drawable.ic_done_all) { vm.setAllChecked(true) }
                                entry(R.string.uncheck_all, R.drawable.ic_remove_done) { vm.setAllChecked(false) }
                                entry(R.string.invert_checks, R.drawable.ic_swap_vert) { vm.invertChecked() }
                                entry(R.string.delete_checked, R.drawable.ic_delete) { vm.removeChecked() }
                            }
                        }
                    }
                    Box {
                        AppIconButton(R.drawable.ic_more_vert, stringResource(R.string.more), { menu = true })
                        AppMenu(menu, { menu = false }) {
                            @Composable
                            fun entry(text: Int, icon: Int, action: () -> Unit) = MenuItem(stringResource(text), icon) { menu = false; action() }
                            entry(if (entity?.pinned == true) R.string.unpin else R.string.pin, R.drawable.ic_push_pin) { notes.setPinned(vm.noteId, entity?.pinned != true) }
                            if (entity?.trashedAt == null) entry(R.string.reminder, R.drawable.ic_alarm_add) { sheet = EditorSheet.REMINDER }
                            entry(R.string.color, R.drawable.ic_palette) { sheet = EditorSheet.COLOR }
                            if (settings.foldersEnabled) entry(R.string.move_to_folder, R.drawable.ic_drive_file_move) { sheet = EditorSheet.FOLDER }
                            entry(R.string.add_shortcut, R.drawable.ic_add_to_home_screen) { notes.pinShortcut(vm.noteId, vm.title.text.toString(), vm.kind) }
                            if (editable) entry(if (isChecklist) R.string.to_note else R.string.to_checklist, if (isChecklist) R.drawable.ic_notes else R.drawable.ic_checklist) { vm.convert() }
                            entry(R.string.find_and_replace, R.drawable.ic_find_replace) { finding = true }
                            if (entity?.trashedAt == null) {
                                val readOnly = entity?.readOnly == true
                                entry(if (readOnly) R.string.read_only_off else R.string.read_only_on, if (readOnly) R.drawable.ic_edit else R.drawable.ic_edit_off) { notes.setReadOnly(vm.noteId, !readOnly) }
                                val locked = entity?.locked == true
                                entry(if (locked) R.string.unlock_forever else R.string.lock_note, if (locked) R.drawable.ic_lock_open else R.drawable.ic_lock) {
                                    if (!locked && !notes.lock.isAvailable()) say(R.string.no_screen_lock)
                                    else { notes.lock.openNote(vm.noteId); vm.setLocked(!locked) }
                                }
                                if (editable) entry(R.string.versions, R.drawable.ic_history) { sheet = EditorSheet.VERSIONS }
                            }
                            entry(R.string.share, R.drawable.ic_share) {
                                val c = vm.content()
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, c.title).putExtra(Intent.EXTRA_TEXT, c.toPlainText(withTitle = true))
                                context.startActivity(Intent.createChooser(send, null))
                            }
                            entry(R.string.print, R.drawable.ic_print) { NotePrinter(vm.title.text.toString().ifBlank { "Note" }, vm.content()).print(context) }
                            HorizontalDivider()
                            if (entity?.trashedAt != null) entry(R.string.restore, R.drawable.ic_restore_from_trash) { notes.restore(vm.noteId) }
                            else {
                                if (entity?.archivedAt != null) entry(R.string.unarchive, R.drawable.ic_unarchive) { notes.unarchive(vm.noteId); onBack() }
                                else entry(R.string.archive_action, R.drawable.ic_archive) { notes.archive(vm.noteId); onBack() }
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
            val mark = SpanStyle(background = MaterialTheme.colorScheme.primary, color = MaterialTheme.colorScheme.onPrimary)
            val highlight = if (terms.isEmpty()) null else OutputTransformation {
                SearchText.findAll(asCharSequence().toString(), terms).forEach { addStyle(mark, it.first, it.last + 1) }
            }
            val scroll = rememberScrollState()
            var layout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }

            if (filtering) BarField(filter, { filter = it }, stringResource(R.string.filter_items)) { filtering = false; filter = "" }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                Background(notes, settings.backgroundFile)
                val titleField: @Composable () -> Unit = {
                    Column {
                        TitleField(vm, editable, style, noteColor(entity.color, MaterialTheme.colorScheme.onSurface), highlight, titleFocus)
                        PictureStrip(notes.pictures, attachments, editable, notes::removePicture)
                    }
                }
                if (isChecklist) {
                    ChecklistEditor(
                        vm, editable, filter, settings.newItemButton, style, highlight, terms, mark, PaddingValues(bottom = 48.dp),
                        onMoveToOther = { itemKey = it.key; sheet = EditorSheet.MOVE_ITEM },
                        onReminder = { itemKey = it.key; sheet = EditorSheet.ITEM_REMINDER },
                    ) { titleField() }
                } else Column(Modifier.fillMaxSize()) {
                    titleField()
                    if (editable) BodyField(vm, style, highlight, settings.ruledLines, scroll, bodyFocus, Modifier.weight(1f)) { layout = it }
                    else ReadOnlyText(
                        vm.body.text.toString(), style.copy(color = MaterialTheme.colorScheme.onSurface), terms, mark,
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
                    ) { result -> layout = { result } }
                }
            }
            if (settings.showCounts && !finding) {
                val text = if (isChecklist) vm.rows.joinToString("\n") { it.text.text } else vm.body.text.toString()
                Text(
                    stringResource(R.string.counts, TextCounts.words(text), TextCounts.characters(text)), Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium,
                )
            }
            if (finding) FindBar(vm, editable, find, terms, { find = it }, scroll, { layout?.invoke() }) { finding = false; find = "" }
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
                    vm.rows.firstOrNull { it.key == itemKey }?.let { vm.moveRowTo(it, other.id) }
                    close()
                }
            }
        }
        EditorSheet.REMINDER -> ReminderSheet(vm, notes, settings, close)
        EditorSheet.ITEM_REMINDER -> vm.rows.firstOrNull { it.key == itemKey }?.let { ItemReminderSheet(vm, it, notes, close) }
        EditorSheet.VERSIONS -> VersionsSheet(vm, notes, close)
        EditorSheet.SNIPPETS -> SnippetsSheet(vm, notes, close)
        null -> Unit
    }
}

/** A locked note does not show in screenshots or in the recent apps. */
@Composable
private fun SecureWindow() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        // During the change from one locked note to a different one, two editors use the window.
        secureUsers[window] = (secureUsers[window] ?: 0) + 1
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            val left = (secureUsers[window] ?: 1) - 1
            secureUsers[window] = left
            if (left == 0) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

/** Only for the main thread. */
private val secureUsers = WeakHashMap<Window, Int>()

/** The search in the list finds all the words in any order. A search in the note finds the text as the user wrote it. */
private fun searchTerms(find: String, fromList: String): List<String> =
    if (find == fromList) SearchText.words(find) else listOfNotNull(SearchText.normalize(find.trim()).ifEmpty { null })

/** Refuses a change that would make the note too long. It never cuts the text. */
fun EditorViewModel.limit(max: Int) = InputTransformation {
    if (length > max && length > originalText.length) { revertAllChanges(); tooLong = true }
}

/** The picture of the user behind the text. A layer of the background color keeps the text easy to read. */
@Composable
private fun Background(notes: EditorNotes, name: String?) {
    if (name == null) return
    val bitmap by produceState<Bitmap?>(null, name) { value = notes.pictures.load(File(notes.backgrounds, name), 1600) }
    bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.75f)))
}

@Composable
private fun TitleField(vm: EditorViewModel, editable: Boolean, style: TextStyle, color: Color, highlight: OutputTransformation?, focus: FocusRequester) {
    val label = stringResource(R.string.title)
    Column {
        BasicTextField(
            vm.title,
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).focusRequester(focus).semantics { contentDescription = label },
            readOnly = !editable,
            inputTransformation = remember(vm) { vm.limit(MAX_TITLE) },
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
        inputTransformation = remember(vm) { vm.limit(NotesRepository.MAX_CHARS) },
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
private fun FindBar(vm: EditorViewModel, editable: Boolean, find: String, terms: List<String>, onFind: (String) -> Unit, scroll: ScrollState, layout: () -> TextLayoutResult?, onClose: () -> Unit) {
    var current by remember(find) { mutableIntStateOf(0) }
    var with by rememberSaveable { mutableStateOf("") }
    val isNote = vm.kind == NoteKind.NOTE
    val hits = if (terms.isEmpty() || !isNote) emptyList() else SearchText.findAll(vm.body.text.toString(), terms)
    val total = if (isNote) hits.size else if (terms.isEmpty()) 0 else vm.rows.sumOf { SearchText.findAll(it.text.text.toString(), terms).size }
    // With more words from the search in the list, "Replace" would change each single word.
    val canReplace = total > 0 && terms.size == 1
    LaunchedEffect(current, terms, hits.size) {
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
        if (editable) TextField(
            with, { with = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(stringResource(R.string.replace_with)) },
            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
        )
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
        if (editable) Row(Modifier.fillMaxWidth(), Arrangement.End) {
            if (isNote) TextButton({ hits.getOrNull(current.coerceAtMost(total - 1))?.let { vm.replaceAt(it, with) } }, enabled = canReplace) { Text(stringResource(R.string.replace)) }
            TextButton({ vm.replaceAll(find, with) }, enabled = canReplace) { Text(stringResource(R.string.replace_all)) }
        }
    }
}
