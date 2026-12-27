package com.wolfcola.simplenotepadcontinued.ui.list

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.FolderFilter
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import com.wolfcola.simplenotepadcontinued.data.db.FolderEntity
import com.wolfcola.simplenotepadcontinued.data.db.FolderWithCount
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.data.inFolder
import com.wolfcola.simplenotepadcontinued.data.inView
import com.wolfcola.simplenotepadcontinued.data.ordered
import com.wolfcola.simplenotepadcontinued.text.SearchText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NotesUiState(
    val view: NoteView = NoteView.ACTIVE,
    /** null while the first database read is not complete. */
    val rows: List<NoteListRow>? = null,
    val folders: List<FolderWithCount> = emptyList(),
    val filter: FolderFilter = FolderFilter.All,
    val query: String = "",
    val words: List<String> = emptyList(),
    val selection: Set<Long> = emptySet(),
    val settings: AppSettings = AppSettings(),
)

/** A completed action that the user can undo from the snackbar. */
data class UndoableAction(val kind: Kind, val count: Int, val undo: suspend () -> Unit) {
    enum class Kind { ARCHIVED, UNARCHIVED, TRASHED, RESTORED, MOVED }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NotesViewModel(
    val view: NoteView,
    private val repository: NotesRepository,
    settings: StateFlow<AppSettings?>,
    start: FolderFilter = FolderFilter.All,
) : ViewModel() {

    var filter by mutableStateOf(start)
    var query by mutableStateOf("")
    var selection by mutableStateOf(emptySet<Long>())
        private set
    var lastAction by mutableStateOf<UndoableAction?>(null)

    val state: StateFlow<NotesUiState> = combine(
        snapshotFlow { query }.flatMapLatest { q ->
            if (SearchText.words(q).isEmpty()) repository.notes else repository.search(q)
        },
        repository.folders,
        settings.filterNotNull(),
        snapshotFlow { Triple(filter, query, selection) },
    ) { notes, folders, s, (f, q, sel) ->
        val words = SearchText.words(q)
        // A search looks in all folders. If the folder does not exist now, show all notes.
        val active = f.takeIf {
            view == NoteView.ACTIVE && s.foldersEnabled && words.isEmpty() &&
                (it !is FolderFilter.One || folders.any { x -> x.folder.id == it.id })
        } ?: FolderFilter.All
        val rows = notes.inView(view).inFolder(active).ordered(s.sort, s.sortAscending)
        val visible = rows.mapTo(HashSet()) { it.id }
        NotesUiState(view, rows, folders, active, q, words, sel.filterTo(HashSet()) { it in visible }, s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NotesUiState(view))

    fun toggleSelected(id: Long) { selection = if (id in selection) selection - id else selection + id }
    fun selectAll() { selection = state.value.rows.orEmpty().mapTo(HashSet()) { it.id } }
    fun clearSelection() { selection = emptySet() }

    fun create(kind: NoteKind, onCreated: (Long) -> Unit) {
        val folder = (state.value.filter as? FolderFilter.One)?.id
        viewModelScope.launch { onCreated(repository.create(NoteContent(kind), folder)) }
    }

    private fun act(kind: UndoableAction.Kind, ids: Collection<Long>, action: suspend (List<Long>) -> Unit, undo: suspend (List<Long>) -> Unit) {
        val list = ids.toList().ifEmpty { return }
        clearSelection()
        viewModelScope.launch {
            action(list)
            lastAction = UndoableAction(kind, list.size) { undo(list) }
        }
    }

    fun archive(ids: Collection<Long>) = act(UndoableAction.Kind.ARCHIVED, ids, repository::archive, repository::unarchive)
    fun unarchive(ids: Collection<Long>) = act(UndoableAction.Kind.UNARCHIVED, ids, repository::unarchive, repository::archive)
    fun trash(ids: Collection<Long>) = act(UndoableAction.Kind.TRASHED, ids, repository::trash, repository::restore)
    fun restore(ids: Collection<Long>) = act(UndoableAction.Kind.RESTORED, ids, repository::restore, repository::trash)

    fun moveToFolder(ids: Collection<Long>, folderId: Long?) {
        val before = state.value.rows.orEmpty().filter { it.id in ids }.groupBy({ it.folderId }, { it.id })
        act(UndoableAction.Kind.MOVED, ids, { repository.dao.setFolder(it, folderId) }) {
            before.forEach { (folder, list) -> repository.dao.setFolder(list, folder) }
        }
    }

    fun runUndo(action: UndoableAction) { viewModelScope.launch { action.undo() } }

    fun deleteForever(ids: Collection<Long>) { clearSelection(); viewModelScope.launch { repository.deleteForever(ids.toList()) } }
    fun emptyTrash() { clearSelection(); viewModelScope.launch { repository.emptyTrash() } }

    fun setColor(ids: Collection<Long>, color: Int) { clearSelection(); viewModelScope.launch { repository.dao.setColor(ids.toList(), color) } }

    /** Pins all, or unpins all if every selected note is pinned. */
    fun togglePinned(ids: Collection<Long>) {
        val pin = state.value.rows.orEmpty().any { it.id in ids && !it.pinned }
        clearSelection()
        viewModelScope.launch { repository.dao.setPinned(ids.toList(), pin) }
    }

    fun addFolder(name: String, color: Int, onAdded: (Long) -> Unit = {}) { viewModelScope.launch { onAdded(repository.addFolder(name, color)) } }
    fun updateFolder(folder: FolderEntity) { viewModelScope.launch { repository.dao.updateFolder(folder) } }

    /** The notes stay, without a folder. */
    fun deleteFolder(id: Long) { viewModelScope.launch { repository.dao.deleteFolder(id) } }
}
