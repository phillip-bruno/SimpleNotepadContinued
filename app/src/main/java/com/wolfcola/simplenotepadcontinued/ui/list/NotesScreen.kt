package com.wolfcola.simplenotepadcontinued.ui.list

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.FolderFilter
import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.data.SortKey
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.ui.common.AppDialog
import com.wolfcola.simplenotepadcontinued.ui.common.AppIcon
import com.wolfcola.simplenotepadcontinued.ui.common.AppIconButton
import com.wolfcola.simplenotepadcontinued.ui.common.AppMenu
import com.wolfcola.simplenotepadcontinued.ui.common.AppSheet
import com.wolfcola.simplenotepadcontinued.ui.common.ColorPicker
import com.wolfcola.simplenotepadcontinued.ui.common.EmptyState
import com.wolfcola.simplenotepadcontinued.ui.common.MenuItem
import com.wolfcola.simplenotepadcontinued.ui.common.noteColor
import com.wolfcola.simplenotepadcontinued.ui.editor.WarningRow
import kotlinx.coroutines.launch

/** Where the note list can go. */
interface NotesNavigation {
    fun openNote(id: Long, query: String = "")
    fun openView(view: NoteView)
    fun openFolders()
    fun openSettings()
    fun openData()
    fun back()
}

private enum class NotesDialog { COLOR, FOLDER, EMPTY_TRASH, DELETE_FOREVER }

@Composable
fun NotesScreen(vm: NotesViewModel, nav: NotesNavigation, updateSettings: ((AppSettings) -> AppSettings) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var dialog by rememberSaveable { mutableStateOf<NotesDialog?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vm.lastAction) {
        val action = vm.lastAction ?: return@LaunchedEffect
        val text = when (action.kind) {
            UndoableAction.Kind.ARCHIVED -> R.plurals.archived
            UndoableAction.Kind.UNARCHIVED -> R.plurals.unarchived
            UndoableAction.Kind.TRASHED -> R.plurals.trashed
            UndoableAction.Kind.RESTORED -> R.plurals.restored
            UndoableAction.Kind.MOVED -> R.plurals.moved
        }
        val result = snackbar.showSnackbar(
            resources.getQuantityString(text, action.count, action.count), resources.getString(R.string.undo), duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) vm.runUndo(action)
        if (vm.lastAction === action) vm.lastAction = null
    }

    fun endSearch() { searching = false; vm.query = "" }
    BackHandler(searching) { endSearch() }
    BackHandler(state.selection.isNotEmpty()) { vm.clearSelection() }

    Scaffold(
        topBar = {
            when {
                state.selection.isNotEmpty() -> SelectionBar(vm, state, { dialog = it })
                searching -> SearchBar(vm.query, { vm.query = it }, ::endSearch)
                else -> ListBar(state, nav, updateSettings, { searching = true }, { dialog = NotesDialog.EMPTY_TRASH })
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (state.view == NoteView.ACTIVE && state.selection.isEmpty()) NewButtons { kind -> vm.create(kind) { nav.openNote(it) } }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (state.view == NoteView.ACTIVE && state.settings.foldersEnabled && state.words.isEmpty() && state.folders.isNotEmpty()) {
                FolderChips(state) { vm.filter = it }
            }
            if (state.view == NoteView.ACTIVE && state.settings.lastBackupError != null) WarningRow(R.string.backup_warning, nav::openData)
            val rows = state.rows ?: return@Column
            if (rows.isEmpty()) {
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    when {
                        state.words.isNotEmpty() -> EmptyState(R.drawable.ic_search, stringResource(R.string.empty_search))
                        state.view == NoteView.ARCHIVE -> EmptyState(R.drawable.ic_archive, stringResource(R.string.empty_archive))
                        state.view == NoteView.TRASH -> EmptyState(R.drawable.ic_delete, stringResource(R.string.empty_trash_text))
                        else -> EmptyState(R.drawable.ic_notes, stringResource(R.string.empty_notes))
                    }
                }
                return@Column
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 144.dp)) {
                if (state.view == NoteView.TRASH) item {
                    Text(
                        stringResource(R.string.trash_info), Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                items(rows, key = { it.id }) { row ->
                    Column(Modifier.animateItem()) {
                        SwipeRow(vm, state, row) {
                            NoteRow(
                                row, state.words, state.settings.previewLines, state.settings.foldersEnabled && state.filter == FolderFilter.All,
                                selected = row.id in state.selection,
                                onClick = { if (state.selection.isEmpty()) nav.openNote(row.id, state.query) else vm.toggleSelected(row.id) },
                                onLongClick = { vm.toggleSelected(row.id) },
                                modifier = it,
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }

    val close = { dialog = null }
    when (dialog) {
        NotesDialog.COLOR -> AppSheet(stringResource(R.string.color), close) {
            val current = state.rows.orEmpty().filter { it.id in state.selection }.map { it.color }.distinct().singleOrNull()
            ColorPicker(current, { vm.setColor(state.selection, it); close() }, Modifier.padding(horizontal = 16.dp))
        }
        NotesDialog.FOLDER -> FolderSheet(
            state.folders.map { it.folder }, current = null, onDismiss = close,
            onAdd = { name, color -> vm.addFolder(name, color) },
        ) { vm.moveToFolder(state.selection, it); close() }
        NotesDialog.EMPTY_TRASH -> AppDialog(
            stringResource(R.string.empty_trash_question), close, stringResource(R.string.empty_trash), { vm.emptyTrash(); close() },
        ) { Text(stringResource(R.string.cannot_undo)) }
        NotesDialog.DELETE_FOREVER -> AppDialog(
            pluralStringResource(R.plurals.delete_forever_question, state.selection.size, state.selection.size), close,
            stringResource(R.string.delete_forever), { vm.deleteForever(state.selection); close() },
        ) { Text(stringResource(R.string.cannot_undo)) }
        null -> Unit
    }
}

@Composable
private fun NewButtons(onNew: (NoteKind) -> Unit) =
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SmallFloatingActionButton(
            { onNew(NoteKind.CHECKLIST) },
            containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) { AppIcon(R.drawable.ic_checklist, stringResource(R.string.new_checklist)) }
        FloatingActionButton({ onNew(NoteKind.NOTE) }) { AppIcon(R.drawable.ic_edit, stringResource(R.string.new_note)) }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListBar(
    state: NotesUiState,
    nav: NotesNavigation,
    updateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSearch: () -> Unit,
    onEmptyTrash: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(false) }
    val active = state.view == NoteView.ACTIVE
    TopAppBar(
        title = {
            Text(stringResource(when (state.view) {
                NoteView.ACTIVE -> R.string.notes
                NoteView.ARCHIVE -> R.string.archive
                NoteView.TRASH -> R.string.trash
            }))
        },
        navigationIcon = { if (!active) AppIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), nav::back) },
        actions = {
            AppIconButton(R.drawable.ic_search, stringResource(R.string.search), onSearch)
            Box {
                AppIconButton(R.drawable.ic_sort, stringResource(R.string.sort), { sort = true })
                AppMenu(sort, { sort = false }) {
                    SortKey.entries.forEach { key ->
                        val label = stringResource(when (key) {
                            SortKey.UPDATED -> R.string.sort_updated
                            SortKey.CREATED -> R.string.sort_created
                            SortKey.TITLE -> R.string.sort_title
                            SortKey.COLOR -> R.string.sort_color
                        })
                        MenuItem(label, if (state.settings.sort == key) R.drawable.ic_check else null) {
                            sort = false
                            // Dates start with the newest note. Titles and colors start with the first one.
                            updateSettings { it.copy(sortKey = key.name, sortAscending = key == SortKey.TITLE || key == SortKey.COLOR) }
                        }
                    }
                    HorizontalDivider()
                    MenuItem(stringResource(R.string.sort_reverse), R.drawable.ic_swap_vert) {
                        sort = false
                        updateSettings { it.copy(sortAscending = !it.sortAscending) }
                    }
                }
            }
            if (state.view != NoteView.ARCHIVE) Box {
                AppIconButton(R.drawable.ic_more_vert, stringResource(R.string.more), { menu = true })
                AppMenu(menu, { menu = false }) {
                    if (active) {
                        if (state.settings.foldersEnabled) MenuItem(stringResource(R.string.folders), R.drawable.ic_folder) { menu = false; nav.openFolders() }
                        MenuItem(stringResource(R.string.archive), R.drawable.ic_archive) { menu = false; nav.openView(NoteView.ARCHIVE) }
                        MenuItem(stringResource(R.string.trash), R.drawable.ic_delete) { menu = false; nav.openView(NoteView.TRASH) }
                        MenuItem(stringResource(R.string.settings), R.drawable.ic_settings) { menu = false; nav.openSettings() }
                    } else MenuItem(stringResource(R.string.empty_trash), R.drawable.ic_delete, enabled = !state.rows.isNullOrEmpty()) { menu = false; onEmptyTrash() }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TopAppBar(
        title = {
            TextField(
                query, onQuery, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        },
        navigationIcon = { AppIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), onClose) },
        actions = { if (query.isNotEmpty()) AppIconButton(R.drawable.ic_close, stringResource(R.string.clear), { onQuery("") }) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(vm: NotesViewModel, state: NotesUiState, open: (NotesDialog) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val ids = state.selection
    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.selected, ids.size, ids.size)) },
        navigationIcon = { AppIconButton(R.drawable.ic_close, stringResource(R.string.cancel), vm::clearSelection) },
        actions = {
            when (state.view) {
                NoteView.ACTIVE -> {
                    AppIconButton(R.drawable.ic_push_pin, stringResource(R.string.pin), { vm.togglePinned(ids) })
                    AppIconButton(R.drawable.ic_palette, stringResource(R.string.color), { open(NotesDialog.COLOR) })
                    if (state.settings.foldersEnabled) {
                        AppIconButton(R.drawable.ic_drive_file_move, stringResource(R.string.move_to_folder), { open(NotesDialog.FOLDER) })
                    }
                    Box {
                        AppIconButton(R.drawable.ic_more_vert, stringResource(R.string.more), { menu = true })
                        AppMenu(menu, { menu = false }) {
                            MenuItem(stringResource(R.string.select_all), R.drawable.ic_select_all) { menu = false; vm.selectAll() }
                            MenuItem(stringResource(R.string.archive_action), R.drawable.ic_archive) { menu = false; vm.archive(ids) }
                            MenuItem(stringResource(R.string.delete), R.drawable.ic_delete) { menu = false; vm.trash(ids) }
                        }
                    }
                }
                NoteView.ARCHIVE -> {
                    AppIconButton(R.drawable.ic_select_all, stringResource(R.string.select_all), vm::selectAll)
                    AppIconButton(R.drawable.ic_unarchive, stringResource(R.string.unarchive), { vm.unarchive(ids) })
                    AppIconButton(R.drawable.ic_delete, stringResource(R.string.delete), { vm.trash(ids) })
                }
                NoteView.TRASH -> {
                    AppIconButton(R.drawable.ic_select_all, stringResource(R.string.select_all), vm::selectAll)
                    AppIconButton(R.drawable.ic_restore_from_trash, stringResource(R.string.restore), { vm.restore(ids) })
                    AppIconButton(R.drawable.ic_delete, stringResource(R.string.delete_forever), { open(NotesDialog.DELETE_FOREVER) })
                }
            }
        },
    )
}

@Composable
private fun FolderChips(state: NotesUiState, onFilter: (FolderFilter) -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    Arrangement.spacedBy(8.dp),
) {
    FilterChip(state.filter == FolderFilter.All, { onFilter(FolderFilter.All) }, { Text(stringResource(R.string.all)) })
    state.folders.forEach { (folder, count) ->
        val filter = FolderFilter.One(folder.id)
        FilterChip(
            state.filter == filter, { onFilter(filter) }, { Text("${folder.name} $count") },
            leadingIcon = { AppIcon(R.drawable.ic_folder, null, tint = noteColor(folder.color, MaterialTheme.colorScheme.onSurfaceVariant)) },
        )
    }
    FilterChip(state.filter == FolderFilter.NoFolder, { onFilter(FolderFilter.NoFolder) }, { Text(stringResource(R.string.no_folder)) })
}

/** Swipe right: archive (or put back). Swipe left: delete. TalkBack gets the same actions in its menu. */
@Composable
private fun SwipeRow(vm: NotesViewModel, state: NotesUiState, row: NoteListRow, content: @Composable RowScope.(Modifier) -> Unit) {
    val ids = listOf(row.id)
    val (startIcon, startLabel, start) = when (state.view) {
        NoteView.ACTIVE -> Triple(R.drawable.ic_archive, R.string.archive_action, { vm.archive(ids) })
        NoteView.ARCHIVE -> Triple(R.drawable.ic_unarchive, R.string.unarchive, { vm.unarchive(ids) })
        NoteView.TRASH -> Triple(R.drawable.ic_restore_from_trash, R.string.restore, { vm.restore(ids) })
    }
    val startText = stringResource(startLabel)
    val deleteText = stringResource(R.string.delete)
    val actions = buildList {
        add(CustomAccessibilityAction(startText) { start(); true })
        if (state.view != NoteView.TRASH) add(CustomAccessibilityAction(deleteText) { vm.trash(ids); true })
    }
    val swipe = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        swipe,
        gesturesEnabled = state.settings.swipeActions && state.selection.isEmpty(),
        enableDismissFromEndToStart = state.view != NoteView.TRASH,
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) start() else vm.trash(ids)
            // With Undo, the same row can come back. It must not stay in the swiped position.
            scope.launch { swipe.reset() }
        },
        backgroundContent = {
            val toEnd = swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            if (swipe.dismissDirection != SwipeToDismissBoxValue.Settled) Box(
                Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.run { if (toEnd) secondaryContainer else errorContainer }).padding(horizontal = 24.dp),
                if (toEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                AppIcon(
                    if (toEnd) startIcon else R.drawable.ic_delete, null,
                    tint = MaterialTheme.colorScheme.run { if (toEnd) onSecondaryContainer else onErrorContainer },
                )
            }
        },
    ) { content(Modifier.semantics { customActions = actions }) }
}
