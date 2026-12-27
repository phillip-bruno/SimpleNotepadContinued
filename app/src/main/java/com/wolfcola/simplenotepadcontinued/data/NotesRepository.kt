package com.wolfcola.simplenotepadcontinued.data

import com.wolfcola.simplenotepadcontinued.data.db.ChecklistItemEntity
import com.wolfcola.simplenotepadcontinued.data.db.FolderEntity
import com.wolfcola.simplenotepadcontinued.data.db.FolderWithCount
import com.wolfcola.simplenotepadcontinued.data.db.NoteEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.data.db.NoteVersionEntity
import com.wolfcola.simplenotepadcontinued.data.db.NotesDao
import com.wolfcola.simplenotepadcontinued.text.SearchText
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class NotesRepository(
    val dao: NotesDao,
    private val picturesDir: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Saves of the same note must keep their order: a slow old save must not replace a new one. */
    private val saveLock = Mutex()

    /** Saves of editors that closed or went to the background. */
    private val openSaves = ConcurrentHashMap<Long, List<Job>>()

    fun trackSave(id: Long, job: Job) {
        openSaves.compute(id) { _, jobs -> jobs.orEmpty().filter { it.isActive } + job }
        job.invokeOnCompletion { openSaves.computeIfPresent(id) { _, jobs -> jobs.filter { it.isActive }.ifEmpty { null } } }
    }

    suspend fun awaitLastSaves(id: Long) { openSaves[id]?.joinAll() }

    val notes: Flow<List<NoteListRow>> = dao.observeAll()
    val folders: Flow<List<FolderWithCount>> = dao.observeFolders()

    /** Notes that contain all the words of [query]. */
    fun search(query: String): Flow<List<NoteListRow>> {
        val w = SearchText.words(query).let { it + List(SearchText.MAX_WORDS - it.size) { "" } }
        return combine(notes, dao.observeMatches(w[0], w[1], w[2], w[3], w[4], w[5])) { rows, ids ->
            val found = ids.toHashSet()
            rows.filter { it.id in found }
        }
    }

    suspend fun create(content: NoteContent, folderId: Long? = null, createdAt: Long = now(), color: Int = 0): Long {
        val note = NoteEntity(
            uid = UUID.randomUUID().toString(), kind = content.kind, title = content.title, body = content.body,
            folderId = folderId, color = color, createdAt = createdAt, updatedAt = createdAt,
        )
        return dao.createNote(note, content.items.map { it.toEntity(0) })
    }

    suspend fun load(id: Long): Pair<NoteEntity, NoteContent>? {
        val note = dao.note(id) ?: return null
        return note to NoteContent(note.kind, note.title, note.body, dao.items(id).map { it.toContent() })
    }

    /**
     * Saves the text of a note. If the text is different, the old text becomes a version, but not
     * more frequently than each [VERSION_INTERVAL_MS]. Returns the ids of the items, in order.
     */
    suspend fun save(id: Long, content: NoteContent, forceVersion: Boolean = false): List<Long> = saveLock.withLock {
        val (note, old) = load(id) ?: return emptyList()
        if (old.sameAs(content)) return dao.items(id).map { it.id }
        val time = now()
        if (!old.isBlank) {
            val last = dao.latestVersion(id)
            if (forceVersion || last == null || time - last.savedAt >= VERSION_INTERVAL_MS) {
                val text = if (old.kind == NoteKind.NOTE) old.body else ItemsJson.encode(old.items)
                dao.insertVersion(NoteVersionEntity(noteId = id, savedAt = time, kind = old.kind, title = old.title, content = text))
                dao.trimVersions(id, VERSIONS_TO_KEEP)
            }
        }
        dao.saveNote(
            note.copy(kind = content.kind, title = content.title, body = content.body, updatedAt = time),
            content.items.map { it.toEntity(id) },
        )
        dao.items(id).map { it.id }
    }

    suspend fun setLocked(id: Long, locked: Boolean) = saveLock.withLock {
        // saveNote writes the search text again. The text of a locked note must leave the search index.
        dao.note(id)?.let { dao.saveNote(it.copy(locked = locked), null) }
        Unit
    }

    fun versionContent(version: NoteVersionEntity): NoteContent = when (version.kind) {
        NoteKind.NOTE -> NoteContent(NoteKind.NOTE, version.title, version.content)
        NoteKind.CHECKLIST -> NoteContent(NoteKind.CHECKLIST, version.title, items = ItemsJson.decode(version.content))
    }

    /** Adds [items] to the end of a different checklist. */
    suspend fun appendItems(id: Long, items: List<ItemContent>): Boolean {
        val (note, content) = load(id) ?: return false
        if (note.kind != NoteKind.CHECKLIST) return false
        save(id, content.copy(items = content.items + items.map { it.copy(id = 0) }))
        return true
    }

    /** Adds shared text to the end of a note. */
    suspend fun appendText(id: Long, text: String) {
        val (_, content) = load(id) ?: return
        save(
            id,
            if (content.kind == NoteKind.CHECKLIST) {
                content.copy(items = content.items + text.lines().filter { it.isNotBlank() }.map(NoteContent::parseItem))
            } else {
                content.copy(body = if (content.body.isBlank()) text else content.body.trimEnd('\n') + "\n\n" + text)
            },
        )
    }

    suspend fun archive(ids: List<Long>) = dao.setArchived(ids, now())
    suspend fun unarchive(ids: List<Long>) = dao.setArchived(ids, null)
    suspend fun trash(ids: List<Long>) = dao.setTrashed(ids, now())
    suspend fun restore(ids: List<Long>) = dao.setTrashed(ids, null)

    suspend fun deleteForever(ids: List<Long>) {
        dao.deleteNotes(ids)
        cleanPictures()
    }

    suspend fun emptyTrash() = deleteForever(dao.trashedIds())

    /** Deletes a new note that the user left empty. */
    suspend fun deleteIfEmpty(id: Long): Boolean = saveLock.withLock {
        val (note, content) = load(id) ?: return false
        if (!content.isBlank || note.locked || dao.attachments(id).isNotEmpty() || dao.reminder(id) != null) return false
        dao.deleteNotes(listOf(id))
        true
    }

    /** Daily work: empties the trash of old notes. */
    suspend fun deleteOldTrash() {
        val old = dao.trashedBefore(now() - TRASH_KEEP_MS)
        if (old.isNotEmpty()) deleteForever(old)
    }

    /** Deletes picture files that no note uses. New files get one hour, because their row can still be missing. */
    suspend fun cleanPictures() {
        val used = dao.attachmentFiles().toHashSet()
        val limit = now() - TimeUnit.HOURS.toMillis(1)
        picturesDir.listFiles()?.forEach { if (it.name !in used && it.lastModified() < limit) it.delete() }
    }

    suspend fun addFolder(name: String, color: Int): Long =
        dao.insertFolder(FolderEntity(name = name.trim(), color = color, position = dao.folders().size))

    suspend fun pictureFile(name: String): File = File(picturesDir, name)

    companion object {
        const val VERSIONS_TO_KEEP = 10
        const val TRASH_DAYS = 30
        val TRASH_KEEP_MS: Long = TimeUnit.DAYS.toMillis(TRASH_DAYS.toLong())
        val VERSION_INTERVAL_MS: Long = TimeUnit.MINUTES.toMillis(10)
    }
}

fun ChecklistItemEntity.toContent() = ItemContent(text, checked, struck, priority, id = id, key = id)

fun ItemContent.toEntity(noteId: Long) =
    ChecklistItemEntity(id = id, noteId = noteId, text = text, checked = checked, struck = struck, priority = priority, position = 0)
