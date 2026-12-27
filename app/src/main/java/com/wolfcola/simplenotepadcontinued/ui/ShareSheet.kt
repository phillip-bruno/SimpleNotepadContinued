package com.wolfcola.simplenotepadcontinued.ui

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wolfcola.simplenotepadcontinued.AppContainer
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.inView
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest
import com.wolfcola.simplenotepadcontinued.ui.common.AppSheet
import com.wolfcola.simplenotepadcontinued.ui.list.SheetRow
import com.wolfcola.simplenotepadcontinued.ui.list.noteTitle
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Puts shared text or pictures into a new note, or at the end of an existing note. */
suspend fun AppContainer.saveShare(share: LaunchRequest.Share, noteId: Long?, kind: NoteKind = NoteKind.NOTE): Long {
    // The title of a web page is useful in the middle of a note too.
    val text = listOf(share.title, share.text).filter { it.isNotBlank() }.distinct().joinToString("\n")
    // If the note is too long for this text, the text goes to a new note.
    val id = noteId?.takeIf { text.isEmpty() || repository.appendText(it, text) } ?: run {
        val note = NoteContent(NoteKind.NOTE, share.title, share.text)
        repository.create(if (kind == NoteKind.CHECKLIST) note.toChecklist() else note)
    }
    share.pictures.forEach { pictures.add(id, it) }
    return id
}

@Composable
fun ShareSheet(container: AppContainer, share: LaunchRequest.Share, onDone: (Long?) -> Unit) = AppSheet(stringResource(R.string.save_to), { onDone(null) }) {
    val scope = rememberCoroutineScope()
    val notes by container.repository.notes.collectAsStateWithLifecycle(emptyList())
    // The save continues if the user closes the app at once.
    fun save(id: Long?, kind: NoteKind = NoteKind.NOTE) { scope.launch { onDone(container.ioScope.async { container.saveShare(share, id, kind) }.await()) } }
    SheetRow(stringResource(R.string.new_note), R.drawable.ic_note_add) { save(null) }
    if (share.text.isNotBlank()) SheetRow(stringResource(R.string.new_checklist), R.drawable.ic_checklist) { save(null, NoteKind.CHECKLIST) }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    notes.inView(NoteView.ACTIVE).filter { !it.locked && !it.readOnly }.sortedByDescending { it.updatedAt }.take(30).forEach { note ->
        SheetRow(noteTitle(note), if (note.kind == NoteKind.NOTE) R.drawable.ic_notes else R.drawable.ic_checklist) { save(note.id) }
    }
}
