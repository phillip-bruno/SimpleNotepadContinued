package com.wolfcola.simplenotepadcontinued.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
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
import com.wolfcola.simplenotepadcontinued.data.NoteFont
import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest
import com.wolfcola.simplenotepadcontinued.ui.common.EmptyState
import com.wolfcola.simplenotepadcontinued.ui.data.DataScreen
import com.wolfcola.simplenotepadcontinued.ui.data.DataViewModel
import com.wolfcola.simplenotepadcontinued.ui.editor.EditorNotes
import com.wolfcola.simplenotepadcontinued.ui.editor.EditorScreen
import com.wolfcola.simplenotepadcontinued.ui.editor.EditorViewModel
import com.wolfcola.simplenotepadcontinued.ui.editor.LocalCustomFont
import com.wolfcola.simplenotepadcontinued.ui.list.FoldersScreen
import com.wolfcola.simplenotepadcontinued.ui.list.NotesNavigation
import com.wolfcola.simplenotepadcontinued.ui.list.NotesScreen
import com.wolfcola.simplenotepadcontinued.ui.list.NotesViewModel
import com.wolfcola.simplenotepadcontinued.ui.settings.SettingsActions
import com.wolfcola.simplenotepadcontinued.ui.settings.SettingsScreen
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.Serializable

@Serializable data class NotesKey(
    val view: NoteView = NoteView.ACTIVE,
    val folderId: Long? = null,
    /** Different for each request to open a folder. Thus the list always starts with that folder. */
    val request: Long = 0,
) : NavKey
@Serializable data class EditorKey(val noteId: Long, val find: String = "") : NavKey
@Serializable data object FoldersKey : NavKey
@Serializable data object SettingsKey : NavKey
@Serializable data object DataKey : NavKey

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
                is LaunchRequest.Share -> container.incoming.value = r
                is LaunchRequest.OpenFolder -> { backStack.clear(); backStack.add(NotesKey(folderId = r.id, request = System.nanoTime())) }
                is LaunchRequest.NewNote -> backStack.openEditor(container.repository.create(NoteContent(r.kind), r.folderId))
            }
        }
    }
    val editorNotes = remember { EditorNotes(container) }
    val navigation = remember(backStack) {
        object : NotesNavigation {
            override fun openNote(id: Long, query: String) = backStack.openEditor(id, query)
            override fun openView(view: NoteView) { backStack.add(NotesKey(view)) }
            override fun openFolders() { backStack.add(FoldersKey) }
            override fun openSettings() { backStack.add(SettingsKey) }
            override fun openData() { backStack.add(DataKey) }
            override fun back() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
        }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun say(text: Int) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    val actions = remember(backStack) {
        SettingsActions(
            version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
            importFont = { scope.launch { if (!container.files.importFont(it)) say(R.string.font_failed) } },
            setBackground = { scope.launch { if (!container.files.setBackground(it)) say(R.string.picture_failed) } },
            setAppLock = { on ->
                if (on && !container.lock.isAvailable()) say(R.string.no_screen_lock)
                else { container.lock.openApp(); container.settings.update { it.copy(appLock = on) } }
            },
            beforePicker = container.lock::expectReturn,
            openData = { backStack.add(DataKey) },
        )
    }
    val font = remember(s.noteFont, s.customFontName, container.files.fontVersion()) { if (s.noteFont == NoteFont.CUSTOM) container.files.font() else null }
    CompositionLocalProvider(LocalCustomFont provides font) { NavDisplay(
        backStack = backStack,
        onBack = ::back,
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
        sceneStrategies = listOf(rememberListDetailSceneStrategy<NavKey>()),
        entryProvider = entryProvider {
            entry<NotesKey>(metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = {
                Box(Modifier.fillMaxSize(), Alignment.Center) { EmptyState(R.drawable.ic_notes, stringResource(R.string.select_a_note)) }
            })) { key ->
                val vm = viewModel {
                    NotesViewModel(key.view, container.repository, container.settings.settings, key.folderId?.let { FolderFilter.One(it) } ?: FolderFilter.All)
                }
                NotesScreen(vm, navigation, container.settings::update)
            }
            entry<EditorKey>(metadata = ListDetailSceneStrategy.detailPane()) { key ->
                val vm = viewModel { EditorViewModel(key.noteId, container.repository, container.settings.settings, container.ioScope) }
                // On a tablet, a list can be above the editor in the stack. Close the editor and not that list.
                EditorScreen(vm, editorNotes, s, key.find) { backStack.remove(key) }
            }
            entry<FoldersKey> {
                val vm = viewModel { NotesViewModel(NoteView.ACTIVE, container.repository, container.settings.settings) }
                FoldersScreen(vm, onOpen = { id -> backStack.clear(); backStack.add(NotesKey(folderId = id, request = System.nanoTime())) }, onBack = ::back, onPin = container.shortcuts::pinFolder)
            }
            entry<SettingsKey> { SettingsScreen(s, container.settings::update, actions, onBack = ::back) }
            entry<DataKey> { DataScreen(viewModel { DataViewModel(container) }, s, container.lock, ::back) }
        },
    ) }
    val incoming by container.incoming.collectAsStateWithLifecycle()
    incoming?.let { share -> ShareSheet(container, share) { id -> container.incoming.value = null; id?.let { backStack.openEditor(it) } } }
}
