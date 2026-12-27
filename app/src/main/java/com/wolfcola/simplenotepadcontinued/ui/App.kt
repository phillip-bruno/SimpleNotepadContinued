package com.wolfcola.simplenotepadcontinued.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.wolfcola.simplenotepadcontinued.AppContainer
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.FolderFilter
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest
import com.wolfcola.simplenotepadcontinued.ui.common.EmptyState
import com.wolfcola.simplenotepadcontinued.ui.editor.EditorNotes
import com.wolfcola.simplenotepadcontinued.ui.editor.EditorScreen
import com.wolfcola.simplenotepadcontinued.ui.editor.EditorViewModel
import com.wolfcola.simplenotepadcontinued.ui.list.FoldersScreen
import com.wolfcola.simplenotepadcontinued.ui.list.NotesNavigation
import com.wolfcola.simplenotepadcontinued.ui.list.NotesScreen
import com.wolfcola.simplenotepadcontinued.ui.list.NotesViewModel
import com.wolfcola.simplenotepadcontinued.ui.settings.SettingsScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.Serializable

@Serializable data class NotesKey(val view: NoteView = NoteView.ACTIVE, val folderId: Long? = null) : NavKey
@Serializable data class EditorKey(val noteId: Long, val find: String = "") : NavKey
@Serializable data object FoldersKey : NavKey
@Serializable data object SettingsKey : NavKey

/** Opens a note. There is a maximum of one open editor, also on a tablet. */
fun NavBackStack<NavKey>.openEditor(id: Long, find: String = "") {
    if ((lastOrNull() as? EditorKey)?.noteId == id) return
    removeAll { it is EditorKey }
    add(EditorKey(id, find))
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun App(
    container: AppContainer,
    backStack: NavBackStack<NavKey> = rememberNavBackStack(NotesKey()),
    requests: MutableStateFlow<LaunchRequest?> = remember { MutableStateFlow(null) },
) {
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val s = settings ?: return
    fun back() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    LaunchedEffect(requests) {
        requests.filterNotNull().collect { r ->
            requests.value = null
            when (r) {
                is LaunchRequest.OpenNote -> backStack.openEditor(r.id)
                is LaunchRequest.OpenFolder -> { backStack.clear(); backStack.add(NotesKey(folderId = r.id)) }
                is LaunchRequest.NewNote -> backStack.openEditor(container.repository.create(NoteContent(r.kind), r.folderId))
            }
        }
    }
    val editorNotes = remember { EditorNotes(container.repository, container.ioScope, container.shortcuts) }
    val navigation = remember(backStack) {
        object : NotesNavigation {
            override fun openNote(id: Long, query: String) = backStack.openEditor(id, query)
            override fun openView(view: NoteView) { backStack.add(NotesKey(view)) }
            override fun openFolders() { backStack.add(FoldersKey) }
            override fun openSettings() { backStack.add(SettingsKey) }
            override fun back() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
        }
    }
    NavDisplay(
        backStack = backStack,
        onBack = ::back,
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
        sceneStrategies = listOf(rememberListDetailSceneStrategy<NavKey>()),
        entryProvider = entryProvider {
            entry<NotesKey>(metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = {
                Box(Modifier.fillMaxSize(), Alignment.Center) { EmptyState(R.drawable.ic_notes, stringResource(R.string.select_a_note)) }
            })) { key ->
                val vm = viewModel { NotesViewModel(key.view, container.repository, container.settings.settings) }
                LaunchedEffect(key) { key.folderId?.let { vm.filter = FolderFilter.One(it) } }
                NotesScreen(vm, navigation, container.settings::update)
            }
            entry<EditorKey>(metadata = ListDetailSceneStrategy.detailPane()) { key ->
                val vm = viewModel { EditorViewModel(key.noteId, container.repository, container.settings.settings, container.ioScope) }
                EditorScreen(vm, editorNotes, s, key.find, ::back)
            }
            entry<FoldersKey> {
                val vm = viewModel { NotesViewModel(NoteView.ACTIVE, container.repository, container.settings.settings) }
                FoldersScreen(vm, onOpen = { id -> backStack.clear(); backStack.add(NotesKey(folderId = id)) }, onBack = ::back, onPin = container.shortcuts::pinFolder)
            }
            entry<SettingsKey> { SettingsScreen(s, container.settings::update, onBack = ::back) }
        },
    )
}
