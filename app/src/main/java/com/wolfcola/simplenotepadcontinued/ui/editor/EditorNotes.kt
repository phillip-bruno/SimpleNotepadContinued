package com.wolfcola.simplenotepadcontinued.ui.editor

import android.net.Uri
import com.wolfcola.simplenotepadcontinued.AppContainer
import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.data.db.AttachmentEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.data.db.NoteVersionEntity
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.data.db.SnippetEntity
import com.wolfcola.simplenotepadcontinued.data.inView
import com.wolfcola.simplenotepadcontinued.data.toContent
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime

/** Actions on the note itself, not on its text. They must continue after the editor closes. */
class EditorNotes(private val app: AppContainer) {
    private val repository = app.repository
    private val dao = repository.dao
    val folders = repository.folders
    val lock = app.lock
    val pictures = app.pictures
    val backgrounds: File = app.files.backgrounds

    /** Checklists that can receive an item. A locked list is not in the result. */
    fun checklists(except: Long): Flow<List<NoteListRow>> = repository.notes.map { rows ->
        rows.inView(NoteView.ACTIVE).filter { it.kind == NoteKind.CHECKLIST && it.id != except && !it.locked && !it.readOnly }
            .sortedByDescending { it.updatedAt }
    }

    private fun run(action: suspend () -> Unit): Job = app.ioScope.launch { action() }
    fun pinShortcut(id: Long, title: String, kind: NoteKind) = app.shortcuts.pinNote(id, title, kind)
    fun setPinned(id: Long, pinned: Boolean) = run { dao.setPinned(listOf(id), pinned) }
    fun setReadOnly(id: Long, readOnly: Boolean) = run { dao.setReadOnly(id, readOnly) }
    fun setColor(id: Long, color: Int) = run { dao.setColor(listOf(id), color) }
    fun setFolder(id: Long, folderId: Long?) = run { dao.setFolder(listOf(id), folderId) }
    fun addFolder(name: String, color: Int) = run { repository.addFolder(name, color) }
    fun unarchive(id: Long) = run { repository.unarchive(listOf(id)) }
    fun archive(id: Long) = run { repository.archive(listOf(id)) }
    fun trash(id: Long) = run { repository.trash(listOf(id)) }
    fun restore(id: Long) = run { repository.restore(listOf(id)) }

    // Reminders
    fun reminder(id: Long) = dao.observeReminder(id)
    fun setReminder(id: Long, time: LocalDateTime, repeat: Repeat, days: Int) = run { app.reminders.set(id, time, repeat, days) }
    fun removeReminder(id: Long) = run { app.reminders.remove(id) }
    fun syncItemReminders() = run { app.reminders.syncItems() }
    fun now(): LocalDateTime = app.clock()
    fun setSticky(id: Long, on: Boolean) = app.reminders.setSticky(id, on)
    fun refreshNotifications() = app.reminders.refresh()
    fun exactAlarms() = app.reminders.canBeExact()

    // Pictures
    fun attachments(id: Long) = dao.observeAttachments(id)
    fun removePicture(p: AttachmentEntity) = run { app.pictures.remove(p) }

    /** @param camera the temporary file of the camera, which is not necessary after the copy. */
    fun addPictures(id: Long, uris: List<Uri>, camera: File? = null, onFailure: () -> Unit) {
        val job = run {
            val failed = uris.count { !app.pictures.add(id, it) }
            if (failed > 0) onFailure() else camera?.delete()
        }
        // A new note with only a picture is not empty. The editor waits for this work before it removes an empty note.
        repository.pictureCopies.track(id, job)
    }

    // Versions and frequent texts
    fun versions(id: Long) = dao.observeVersions(id)
    fun versionText(v: NoteVersionEntity): String = v.toContent().toPlainText(withTitle = true)
    val snippets = dao.observeSnippets()
    fun putSnippet(s: SnippetEntity) = run { dao.putSnippet(s) }
    fun deleteSnippet(id: Long) = run { dao.deleteSnippet(id) }
}
