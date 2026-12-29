package com.wolfcola.simplenotepadcontinued.data

import com.wolfcola.simplenotepadcontinued.data.db.ChecklistItemEntity
import com.wolfcola.simplenotepadcontinued.data.db.FolderEntity
import com.wolfcola.simplenotepadcontinued.data.db.FolderWithCount
import com.wolfcola.simplenotepadcontinued.data.db.NoteEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.data.db.NoteVersionEntity
import com.wolfcola.simplenotepadcontinued.data.db.NotesDao
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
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
    val saves = NoteJobs()

    /** Copies of new pictures. They can take much longer than a save, so that only the clean-up waits for them. */
    val pictureCopies = NoteJobs()

    private val openEditors = ConcurrentHashMap<Long, Int>()
    fun editorOpened(id: Long) { openEditors.merge(id, 1, Int::plus) }
    fun editorClosed(id: Long) { openEditors.computeIfPresent(id) { _, n -> (n - 1).takeIf { it > 0 } } }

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
    suspend fun save(id: Long, content: NoteContent, forceVersion: Boolean = false): List<Long> = edit(id, forceVersion) { content }.orEmpty()

    private suspend fun edit(id: Long, forceVersion: Boolean = false, change: (NoteContent) -> NoteContent?): List<Long>? =
        saveLock.withLock { dao.editText(id, now(), forceVersion, change) }

    suspend fun setLocked(id: Long, locked: Boolean) = saveLock.withLock { dao.setLocked(id, locked) }

    /** Adds [items] to the end of a different checklist. */
    suspend fun appendItems(id: Long, items: List<ItemContent>): Boolean = edit(id) { content ->
        if (content.kind == NoteKind.CHECKLIST) content.copy(items = content.items + items.map { it.copy(id = 0) }) else null
    } != null

    /**
     * Adds one item from a widget. Returns false if the user cannot change the checklist now.
     * @param aboveChecked puts the item above the checked items at the end, as the editor does for "Checked items at the bottom".
     */
    suspend fun addItem(id: Long, item: ItemContent, aboveChecked: Boolean): Boolean {
        // An editor that closed a moment ago possibly still saves.
        saves.await(id)
        if (dao.note(id)?.canAddItem != true) return false
        return edit(id) { content ->
            if (content.kind != NoteKind.CHECKLIST) return@edit null
            val at = if (aboveChecked) content.items.indexOfLast { !it.checked } + 1 else content.items.size
            content.copy(items = content.items.toMutableList().apply { add(at, item.copy(id = 0)) })
        } != null
    }

    /** Adds shared text to the end of a note. Returns false if the note does not exist or would become too long. */
    suspend fun appendText(id: Long, text: String): Boolean = edit(id) { content ->
        if (content.kind == NoteKind.CHECKLIST) {
            content.copy(items = content.items + text.lines().filter { it.isNotBlank() }.map(NoteContent::parseItem))
        } else {
            content.copy(body = if (content.body.isBlank()) text else content.body.trimEnd('\n') + "\n\n" + text).takeIf { it.body.length <= MAX_CHARS }
        }
    } != null

    suspend fun archive(ids: List<Long>) = dao.setArchived(ids, now())
    suspend fun unarchive(ids: List<Long>) = dao.setArchived(ids, null)
    suspend fun trash(ids: List<Long>) = dao.setTrashed(ids, now())
    suspend fun restore(ids: List<Long>) = dao.setTrashed(ids, null)

    suspend fun deleteForever(ids: List<Long>) {
        dao.deleteNotes(ids)
        cleanPictures()
    }

    suspend fun emptyTrash() = deleteForever(dao.trashedIds())

    /** Removes a note that the user left empty. If it had text before, that text goes to the trash. */
    suspend fun removeIfEmpty(id: Long, longest: NoteContent? = null): Boolean = saveLock.withLock {
        // The user can open the empty note again. Then the new editor does this work later.
        !openEditors.containsKey(id) && dao.removeIfEmpty(id, now(), longest)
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

    companion object {
        /** The longest text of a note. A row of more than 2 MB cannot be read back, and one character can have 3 bytes. */
        const val MAX_CHARS = 500_000
        const val VERSIONS_TO_KEEP = 10
        const val TRASH_DAYS = 30
        val TRASH_KEEP_MS: Long = TimeUnit.DAYS.toMillis(TRASH_DAYS.toLong())
        val VERSION_INTERVAL_MS: Long = TimeUnit.MINUTES.toMillis(10)
    }
}

/** Work that is in progress for each note. */
class NoteJobs {
    private val jobs = ConcurrentHashMap<Long, List<Job>>()

    fun track(id: Long, job: Job) {
        jobs.compute(id) { _, list -> list.orEmpty().filter { it.isActive } + job }
        job.invokeOnCompletion { jobs.computeIfPresent(id) { _, list -> list.filter { it.isActive }.ifEmpty { null } } }
    }

    suspend fun await(id: Long) = jobs[id].orEmpty().joinAll()
}

/** True if a widget can add an item to this note. */
val NoteEntity.canAddItem: Boolean get() = kind == NoteKind.CHECKLIST && !locked && !readOnly && trashedAt == null

fun NoteVersionEntity.toContent(): NoteContent = when (kind) {
    NoteKind.NOTE -> NoteContent(NoteKind.NOTE, title, content)
    NoteKind.CHECKLIST -> NoteContent(NoteKind.CHECKLIST, title, items = ItemsJson.decode(content))
}

fun ChecklistItemEntity.toContent() =
    ItemContent(text, checked, struck, priority, remindAt?.let { ItemReminder(it, repeat, repeatDays) }, id = id, key = id)

fun ItemContent.toEntity(noteId: Long) =
    ChecklistItemEntity(
        id = id, noteId = noteId, text = text, checked = checked, struck = struck, priority = priority, position = 0,
        remindAt = reminder?.firstLocal, repeat = reminder?.repeat ?: Repeat.NONE, repeatDays = reminder?.days ?: 0,
    )
