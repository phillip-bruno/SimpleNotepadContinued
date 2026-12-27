package com.wolfcola.simplenotepadcontinued.ui.editor

import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.data.inView
import com.wolfcola.simplenotepadcontinued.system.Shortcuts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Actions on the note itself, not on its text. They must continue after the editor closes. */
class EditorNotes(private val repository: NotesRepository, private val scope: CoroutineScope, private val shortcuts: Shortcuts) {
    val folders = repository.folders

    /** Checklists that can receive an item. A locked list is not in the result. */
    fun checklists(except: Long): Flow<List<NoteListRow>> = repository.notes.map { rows ->
        rows.inView(NoteView.ACTIVE).filter { it.kind == NoteKind.CHECKLIST && it.id != except && !it.locked && !it.readOnly }
            .sortedByDescending { it.updatedAt }
    }

    private fun run(action: suspend () -> Unit) { scope.launch { action() } }
    fun pinShortcut(id: Long, title: String, kind: NoteKind) = shortcuts.pinNote(id, title, kind)
    fun setPinned(id: Long, pinned: Boolean) = run { repository.dao.setPinned(listOf(id), pinned) }
    fun setColor(id: Long, color: Int) = run { repository.dao.setColor(listOf(id), color) }
    fun setFolder(id: Long, folderId: Long?) = run { repository.dao.setFolder(listOf(id), folderId) }
    fun addFolder(name: String, color: Int) = run { repository.addFolder(name, color) }
    fun archive(id: Long) = run { repository.archive(listOf(id)) }
    fun trash(id: Long) = run { repository.trash(listOf(id)) }
    fun restore(id: Long) = run { repository.restore(listOf(id)) }
}
