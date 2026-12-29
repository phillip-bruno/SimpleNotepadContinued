package com.wolfcola.simplenotepadcontinued.data.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import androidx.room3.Upsert
import com.wolfcola.simplenotepadcontinued.data.ItemsJson
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import com.wolfcola.simplenotepadcontinued.data.SearchIndex
import com.wolfcola.simplenotepadcontinued.data.toContent
import com.wolfcola.simplenotepadcontinued.data.toEntity
import com.wolfcola.simplenotepadcontinued.transfer.BackupData
import com.wolfcola.simplenotepadcontinued.transfer.attachments
import com.wolfcola.simplenotepadcontinued.transfer.itemEntities
import com.wolfcola.simplenotepadcontinued.transfer.reminderFor
import com.wolfcola.simplenotepadcontinued.transfer.snippetEntities
import com.wolfcola.simplenotepadcontinued.transfer.toEntity
import kotlinx.coroutines.flow.Flow

private const val LIST_COLUMNS = """
    n.id, n.kind, n.title, n.color, n.folderId, n.pinned, n.locked, n.readOnly, n.createdAt, n.updatedAt,
    n.archivedAt, n.trashedAt, f.name AS folderName,
    CASE WHEN n.locked THEN ''
         WHEN n.kind = 'NOTE' THEN substr(n.body, 1, 400)
         ELSE COALESCE((SELECT group_concat(t, char(10)) FROM
              (SELECT substr(text, 1, 100) AS t FROM checklist_items
               WHERE noteId = n.id AND checked = 0 ORDER BY position LIMIT 5)), '') END AS preview,
    (SELECT COUNT(*) FROM checklist_items WHERE noteId = n.id) AS itemCount,
    (SELECT COUNT(*) FROM checklist_items WHERE noteId = n.id AND checked = 1) AS checkedCount,
    (SELECT COUNT(*) FROM attachments WHERE noteId = n.id) AS pictureCount,
    COALESCE(r.snoozedUntil, r.nextAt) AS reminderAt, r.firedAt AS reminderFiredAt, r.repeat AS reminderRepeat,
    (SELECT MIN(CASE WHEN i.checked THEN a.nextAt ELSE COALESCE(a.snoozedUntil, a.nextAt) END)
     FROM checklist_items i JOIN item_alarms a ON a.itemId = i.id
     WHERE i.noteId = n.id AND (i.checked = 0 OR a.repeat <> 'NONE')) AS itemReminderAt"""

private const val LIST_FROM = """
    FROM notes n LEFT JOIN folders f ON f.id = n.folderId LEFT JOIN reminders r ON r.noteId = n.id"""

private const val ITEM_ALARMS = """
    SELECT i.id AS itemId, i.noteId, i.text, i.checked, i.remindAt, i.repeat, i.repeatDays, n.title AS noteTitle, n.locked, n.trashedAt,
    a.itemId AS a_itemId, a.firstLocal AS a_firstLocal, a.repeat AS a_repeat, a.repeatDays AS a_repeatDays,
    a.nextAt AS a_nextAt, a.snoozedUntil AS a_snoozedUntil, a.firedAt AS a_firedAt
    FROM checklist_items i JOIN notes n ON n.id = i.noteId LEFT JOIN item_alarms a ON a.itemId = i.id"""

@Dao
interface NotesDao {

    // ---- List and search ----------------------------------------------------------------------

    @Query("SELECT $LIST_COLUMNS $LIST_FROM")
    fun observeAll(): Flow<List<NoteListRow>>

    @Query("SELECT $LIST_COLUMNS $LIST_FROM WHERE n.id = :id")
    suspend fun listRow(id: Long): NoteListRow?

    /** Each word must be in the text. instr() with an empty word is always true. */
    @Query(
        """SELECT noteId FROM note_search WHERE instr(text, :w1) > 0 AND instr(text, :w2) > 0
           AND instr(text, :w3) > 0 AND instr(text, :w4) > 0 AND instr(text, :w5) > 0 AND instr(text, :w6) > 0""",
    )
    fun observeMatches(w1: String, w2: String, w3: String, w4: String, w5: String, w6: String): Flow<List<Long>>

    // ---- Notes --------------------------------------------------------------------------------

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun note(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE id = :id")
    fun observeNote(id: Long): Flow<NoteEntity?>

    @Query("SELECT id FROM notes ORDER BY id")
    suspend fun noteIds(): List<Long>

    @Query("SELECT uid FROM notes")
    suspend fun noteUids(): List<String>

    @Query("SELECT COUNT(*) FROM notes")
    suspend fun noteCount(): Int

    @Query("SELECT COUNT(*) FROM notes WHERE locked = 1")
    suspend fun lockedCount(): Int

    @Insert suspend fun insertNote(note: NoteEntity): Long

    @Query("UPDATE notes SET kind = :kind, title = :title, body = :body, updatedAt = :at WHERE id = :id")
    suspend fun updateText(id: Long, kind: NoteKind, title: String, body: String, at: Long)

    @Query("UPDATE notes SET locked = :locked WHERE id = :id")
    suspend fun updateLocked(id: Long, locked: Boolean)

    @Query("UPDATE notes SET exportKey = :key WHERE id = :id")
    suspend fun setExportKey(id: Long, key: Int?)

    @Query("UPDATE notes SET exportKey = NULL")
    suspend fun clearExportKeys()

    @Query("UPDATE notes SET cursor = :cursor WHERE id = :id")
    suspend fun setCursor(id: Long, cursor: Int)

    @Query("UPDATE notes SET color = :color WHERE id IN (:ids)")
    suspend fun setColor(ids: List<Long>, color: Int)

    @Query("UPDATE notes SET folderId = :folderId WHERE id IN (:ids)")
    suspend fun setFolder(ids: List<Long>, folderId: Long?)

    @Query("UPDATE notes SET pinned = :pinned WHERE id IN (:ids)")
    suspend fun setPinned(ids: List<Long>, pinned: Boolean)

    @Query("UPDATE notes SET readOnly = :readOnly WHERE id = :id")
    suspend fun setReadOnly(id: Long, readOnly: Boolean)

    @Query("UPDATE notes SET archivedAt = :at WHERE id IN (:ids)")
    suspend fun setArchived(ids: List<Long>, at: Long?)

    @Query("UPDATE notes SET trashedAt = :at WHERE id IN (:ids)")
    suspend fun setTrashed(ids: List<Long>, at: Long?)

    @Query("DELETE FROM notes WHERE id IN (:ids)")
    suspend fun deleteNotes(ids: List<Long>)

    @Query("SELECT id FROM notes WHERE trashedAt IS NOT NULL AND trashedAt < :before")
    suspend fun trashedBefore(before: Long): List<Long>

    @Query("SELECT id FROM notes WHERE trashedAt IS NOT NULL")
    suspend fun trashedIds(): List<Long>

    @Upsert suspend fun putSearch(row: NoteSearchEntity)

    // ---- Checklist items ----------------------------------------------------------------------

    @Query("SELECT * FROM checklist_items WHERE noteId = :noteId ORDER BY position, id")
    suspend fun items(noteId: Long): List<ChecklistItemEntity>

    @Query("SELECT * FROM checklist_items WHERE noteId = :noteId ORDER BY position, id")
    fun observeItems(noteId: Long): Flow<List<ChecklistItemEntity>>

    @Insert suspend fun insertItems(items: List<ChecklistItemEntity>)

    @Update suspend fun updateItems(items: List<ChecklistItemEntity>)

    @Query("DELETE FROM checklist_items WHERE id IN (:ids)")
    suspend fun deleteItems(ids: List<Long>)

    @Query("SELECT id FROM checklist_items WHERE noteId = :noteId ORDER BY position, id")
    suspend fun itemIds(noteId: Long): List<Long>

    /** For the widget. It returns 0 if the item does not exist or the note is locked. */
    @Query(
        """UPDATE checklist_items SET checked = :checked WHERE id = :itemId
           AND noteId IN (SELECT id FROM notes WHERE locked = 0 AND readOnly = 0)""",
    )
    suspend fun setChecked(itemId: Long, checked: Boolean): Int

    /** Writes the text, the items and the search text. Items keep their ids, so that the checkboxes of a widget stay correct. */
    private suspend fun writeText(note: NoteEntity, content: NoteContent, at: Long) {
        updateText(note.id, content.kind, content.title, content.body, at)
        val existing = itemIds(note.id)
        val known = existing.toHashSet()
        val rows = content.items.mapIndexed { i, item ->
            item.toEntity(note.id).copy(id = if (item.id in known) item.id else 0, position = i)
        }
        val (old, new) = rows.partition { it.id != 0L }
        // SQLite permits a limited number of values in one statement.
        (existing - old.mapTo(HashSet()) { it.id }).chunked(500).forEach { deleteItems(it) }
        updateItems(old)
        insertItems(new)
        putSearch(NoteSearchEntity(note.id, SearchIndex.textOf(note.copy(title = content.title, body = content.body), rows)))
    }

    /**
     * Changes the text of a note in one transaction, and changes no other column. Thus it cannot
     * cancel a change that occurs at the same time, for example "Delete" or a checkbox in a widget.
     * The old text becomes a version. Returns the ids of the items in order, or null if there is no
     * such note or [change] returns null.
     */
    @Transaction
    suspend fun editText(id: Long, at: Long, forceVersion: Boolean, change: (NoteContent) -> NoteContent?): List<Long>? {
        val note = note(id) ?: return null
        val old = NoteContent(note.kind, note.title, note.body, items(id).map { it.toContent() })
        val new = change(old) ?: return null
        if (old.sameAs(new)) return itemIds(id)
        if (!old.isBlank) {
            val last = latestVersion(id)
            // If the user deletes much of the text, the text before that must always stay as a version.
            if (forceVersion || new.isBlank || new.length * 2 < old.length || last == null || at - last.savedAt >= NotesRepository.VERSION_INTERVAL_MS) {
                val text = if (old.kind == NoteKind.NOTE) old.body else ItemsJson.encode(old.items)
                // A larger row cannot be read back (2 MB cursor window). Only a very large checklist can have this size.
                if (text.length <= NotesRepository.MAX_CHARS + 100_000) {
                    insertVersion(NoteVersionEntity(noteId = id, savedAt = at, kind = old.kind, title = old.title, content = text))
                    trimVersions(id, NotesRepository.VERSIONS_TO_KEEP)
                }
            }
        }
        writeText(note, new, at)
        return itemIds(id)
    }

    /** The text of a locked note must leave the search text at the same time. */
    @Transaction
    suspend fun setLocked(id: Long, locked: Boolean) {
        updateLocked(id, locked)
        note(id)?.let { putSearch(NoteSearchEntity(id, SearchIndex.textOf(it, items(id)))) }
    }

    /**
     * For a note that the user leaves empty. A note that never had text is deleted. If it had text,
     * the user possibly deleted the text by accident: the text goes to the trash.
     * @param longest the longest text while the editor was open. The user can delete the text in many small steps.
     */
    @Transaction
    suspend fun removeIfEmpty(id: Long, at: Long, longest: NoteContent?): Boolean {
        val note = note(id) ?: return false
        val content = NoteContent(note.kind, note.title, note.body, items(id).map { it.toContent() })
        if (!content.isBlank || note.locked || attachments(id).isNotEmpty() || reminder(id) != null) return false
        val last = latestVersion(id)
        if (last == null) deleteNotes(listOf(id)) else {
            val text = last.toContent()
            writeText(note, if (longest != null && longest.length > text.length) longest else text, at)
            setTrashed(listOf(id), at)
        }
        return true
    }

    @Transaction
    suspend fun createNote(note: NoteEntity, items: List<ChecklistItemEntity>): Long {
        val id = insertNote(note)
        insertItems(items.mapIndexed { i, item -> item.copy(id = 0, noteId = id, position = i) })
        putSearch(NoteSearchEntity(id, SearchIndex.textOf(note, items)))
        return id
    }

    @Query("DELETE FROM notes") suspend fun deleteAllNotes()
    @Query("DELETE FROM folders") suspend fun deleteAllFolders()
    @Query("DELETE FROM snippets") suspend fun deleteAllSnippets()

    /** All or nothing: if one note fails, the notes stay as they were. */
    @Transaction
    suspend fun restore(data: BackupData, replace: Boolean): Int {
        if (replace) { deleteAllNotes(); deleteAllFolders(); deleteAllSnippets() }
        val current = folders().associateBy { it.name.lowercase() }
        val folderIds = data.folders.associate { it.id to (current[it.name.lowercase()]?.id ?: insertFolder(it.toEntity())) }
        val known = noteUids().toHashSet()
        var count = 0
        for (n in data.notes) {
            if (!known.add(n.uid)) continue
            val id = createNote(n.toEntity(n.folderId?.let(folderIds::get)), n.itemEntities())
            n.attachments(id).forEach { insertAttachment(it) }
            n.reminderFor(id)?.let { putReminder(it) }
            count++
        }
        val texts = snippets().map { it.text }.toSet()
        snippetEntities(data.snippets.filter { it !in texts }).forEach { putSnippet(it) }
        return count
    }

    // ---- Folders ------------------------------------------------------------------------------

    @Query(
        """SELECT f.*, (SELECT COUNT(*) FROM notes n WHERE n.folderId = f.id
           AND n.archivedAt IS NULL AND n.trashedAt IS NULL) AS noteCount
           FROM folders f ORDER BY f.position, f.name COLLATE NOCASE""",
    )
    fun observeFolders(): Flow<List<FolderWithCount>>

    @Query("SELECT * FROM folders ORDER BY position, name COLLATE NOCASE")
    suspend fun folders(): List<FolderEntity>

    @Insert suspend fun insertFolder(folder: FolderEntity): Long
    @Update suspend fun updateFolder(folder: FolderEntity)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteFolder(id: Long)

    // ---- Pictures -----------------------------------------------------------------------------

    @Query("SELECT * FROM attachments WHERE noteId = :noteId ORDER BY id")
    fun observeAttachments(noteId: Long): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE noteId = :noteId ORDER BY id")
    suspend fun attachments(noteId: Long): List<AttachmentEntity>

    @Query("SELECT fileName FROM attachments")
    suspend fun attachmentFiles(): List<String>

    @Insert suspend fun insertAttachment(attachment: AttachmentEntity): Long

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun deleteAttachment(id: Long)

    // ---- Reminders ----------------------------------------------------------------------------

    @Query("SELECT * FROM reminders WHERE noteId = :noteId")
    suspend fun reminder(noteId: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE noteId = :noteId")
    fun observeReminder(noteId: Long): Flow<ReminderEntity?>

    /** Reminders that still have an alarm. Notes in the trash have no alarms. */
    @Query(
        """SELECT r.* FROM reminders r JOIN notes n ON n.id = r.noteId
           WHERE n.trashedAt IS NULL AND (r.nextAt IS NOT NULL OR r.snoozedUntil IS NOT NULL)""",
    )
    suspend fun activeReminders(): List<ReminderEntity>

    @Upsert suspend fun putReminder(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE noteId = :noteId")
    suspend fun deleteReminder(noteId: Long)

    /** Items that have a reminder, and items that had one. */
    @Query("$ITEM_ALARMS WHERE i.remindAt IS NOT NULL OR a.itemId IS NOT NULL")
    fun observeItemAlarms(): Flow<List<ItemAlarmRow>>

    @Query("$ITEM_ALARMS WHERE i.remindAt IS NOT NULL OR a.itemId IS NOT NULL")
    suspend fun itemAlarms(): List<ItemAlarmRow>

    @Query("$ITEM_ALARMS WHERE i.id = :itemId")
    suspend fun itemAlarm(itemId: Long): ItemAlarmRow?

    @Upsert suspend fun upsertItemAlarm(alarm: ItemAlarmEntity)

    @Query("SELECT COUNT(*) FROM checklist_items WHERE id = :itemId")
    suspend fun itemExists(itemId: Long): Int

    /** The user can delete the item at the same time. Then there is nothing to write. */
    @Transaction
    suspend fun putItemAlarm(alarm: ItemAlarmEntity) { if (itemExists(alarm.itemId) > 0) upsertItemAlarm(alarm) }

    @Query("DELETE FROM item_alarms WHERE itemId = :itemId")
    suspend fun deleteItemAlarm(itemId: Long)

    /** For an alarm and for "Done" in its notification. These also change a locked or read-only note. */
    @Query("UPDATE checklist_items SET checked = :checked WHERE id = :itemId")
    suspend fun setCheckedByReminder(itemId: Long, checked: Boolean)

    // ---- Versions -----------------------------------------------------------------------------

    @Query("SELECT * FROM note_versions WHERE noteId = :noteId ORDER BY savedAt DESC, id DESC")
    fun observeVersions(noteId: Long): Flow<List<NoteVersionEntity>>

    @Query("SELECT * FROM note_versions WHERE noteId = :noteId ORDER BY savedAt DESC, id DESC LIMIT 1")
    suspend fun latestVersion(noteId: Long): NoteVersionEntity?

    @Insert suspend fun insertVersion(version: NoteVersionEntity)

    @Query(
        """DELETE FROM note_versions WHERE noteId = :noteId AND id NOT IN
           (SELECT id FROM note_versions WHERE noteId = :noteId ORDER BY savedAt DESC, id DESC LIMIT :keep)""",
    )
    suspend fun trimVersions(noteId: Long, keep: Int)

    // ---- Frequent texts -----------------------------------------------------------------------

    @Query("SELECT * FROM snippets ORDER BY position, id")
    fun observeSnippets(): Flow<List<SnippetEntity>>

    @Query("SELECT * FROM snippets ORDER BY position, id")
    suspend fun snippets(): List<SnippetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSnippet(snippet: SnippetEntity): Long

    @Query("DELETE FROM snippets WHERE id = :id")
    suspend fun deleteSnippet(id: Long)
}
