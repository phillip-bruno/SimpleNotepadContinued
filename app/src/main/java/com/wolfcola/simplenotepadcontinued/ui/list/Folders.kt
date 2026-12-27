package com.wolfcola.simplenotepadcontinued.ui.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.db.FolderEntity
import com.wolfcola.simplenotepadcontinued.ui.common.AppDialog
import com.wolfcola.simplenotepadcontinued.ui.common.AppIcon
import com.wolfcola.simplenotepadcontinued.ui.common.AppIconButton
import com.wolfcola.simplenotepadcontinued.ui.common.AppListItem
import com.wolfcola.simplenotepadcontinued.ui.common.AppMenu
import com.wolfcola.simplenotepadcontinued.ui.common.AppSheet
import com.wolfcola.simplenotepadcontinued.ui.common.ColorPicker
import com.wolfcola.simplenotepadcontinued.ui.common.EmptyState
import com.wolfcola.simplenotepadcontinued.ui.common.MenuItem
import com.wolfcola.simplenotepadcontinued.ui.common.noteColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersScreen(vm: NotesViewModel, onOpen: (Long) -> Unit, onBack: () -> Unit, onPin: ((FolderEntity) -> Unit)? = null) {
    val state by vm.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FolderEntity?>(null) }
    var deleting by remember { mutableStateOf<FolderEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.folders)) },
                navigationIcon = { AppIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), onBack) },
            )
        },
        floatingActionButton = {
            FloatingActionButton({ adding = true }) { AppIcon(R.drawable.ic_create_new_folder, stringResource(R.string.new_folder)) }
        },
    ) { padding ->
        if (state.rows != null && state.folders.isEmpty()) Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
            EmptyState(R.drawable.ic_folder, stringResource(R.string.empty_folders))
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(state.folders, key = { it.folder.id }) { (folder, count) ->
                var menu by remember { mutableStateOf(false) }
                AppListItem(
                    headline = { Text(folder.name) },
                    modifier = Modifier.clickable { onOpen(folder.id) },
                    supporting = { Text(pluralStringResource(R.plurals.note_count, count, count)) },
                    leading = { AppIcon(R.drawable.ic_folder, null, tint = noteColor(folder.color, MaterialTheme.colorScheme.onSurfaceVariant)) },
                    trailing = {
                        Box {
                            AppIconButton(R.drawable.ic_more_vert, stringResource(R.string.more_for, folder.name), { menu = true })
                            AppMenu(menu, { menu = false }) {
                                MenuItem(stringResource(R.string.edit), R.drawable.ic_edit) { menu = false; editing = folder }
                                if (onPin != null) MenuItem(stringResource(R.string.add_shortcut), R.drawable.ic_add_to_home_screen) { menu = false; onPin(folder) }
                                MenuItem(stringResource(R.string.delete), R.drawable.ic_delete) { menu = false; deleting = folder }
                            }
                        }
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
    if (adding) FolderDialog(null, { adding = false }) { name, color -> vm.addFolder(name, color); adding = false }
    editing?.let { f -> FolderDialog(f, { editing = null }) { name, color -> vm.updateFolder(f.copy(name = name, color = color)); editing = null } }
    deleting?.let { f ->
        AppDialog(
            stringResource(R.string.delete_folder_question, f.name), { deleting = null }, stringResource(R.string.delete),
            { vm.deleteFolder(f.id); deleting = null },
        ) { Text(stringResource(R.string.delete_folder_info)) }
    }
}

@Composable
fun FolderDialog(folder: FolderEntity?, onDismiss: () -> Unit, onConfirm: (String, Int) -> Unit) {
    var name by rememberSaveable { mutableStateOf(folder?.name.orEmpty()) }
    var color by rememberSaveable { mutableIntStateOf(folder?.color ?: 0) }
    AppDialog(
        stringResource(if (folder == null) R.string.new_folder else R.string.edit_folder), onDismiss,
        stringResource(R.string.save), { onConfirm(name.trim(), color) }, confirmEnabled = name.isNotBlank(),
    ) {
        Column {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true)
            ColorPicker(color, { color = it }, Modifier.padding(top = 8.dp))
        }
    }
}

/** Selects a folder for one or more notes. */
@Composable
fun FolderSheet(
    folders: List<FolderEntity>,
    current: Long?,
    onDismiss: () -> Unit,
    onAdd: (String, Int) -> Unit,
    onSelect: (Long?) -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    AppSheet(stringResource(R.string.move_to_folder), onDismiss) {
        SheetRow(stringResource(R.string.no_folder), R.drawable.ic_folder_open) { onSelect(null) }
        folders.forEach { f ->
            SheetRow(f.name, if (f.id == current) R.drawable.ic_check else R.drawable.ic_folder, noteColor(f.color, MaterialTheme.colorScheme.onSurfaceVariant)) { onSelect(f.id) }
        }
        SheetRow(stringResource(R.string.new_folder), R.drawable.ic_create_new_folder) { adding = true }
    }
    if (adding) FolderDialog(null, { adding = false }) { name, color -> onAdd(name, color); adding = false }
}

@Composable
fun SheetRow(
    text: String,
    icon: Int,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    supporting: String? = null,
    onClick: () -> Unit,
) = AppListItem(
    headline = { Text(text) },
    modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp),
    supporting = supporting?.let { { Text(it) } },
    leading = { AppIcon(icon, null, tint = tint) },
)
