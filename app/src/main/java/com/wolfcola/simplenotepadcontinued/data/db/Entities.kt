package com.wolfcola.simplenotepadcontinued.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

enum class NoteKind { NOTE, CHECKLIST }

enum class Repeat { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Index in the note palette. 0 = no color. */
    val color: Int = 0,
    val position: Int = 0,
)

@Entity(
    tableName = "notes",
    foreignKeys = [ForeignKey(FolderEntity::class, ["id"], ["folderId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("folderId"), Index("uid", unique = true)],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Stays the same in backups. Restore uses it to find notes that already exist. */
    val uid: String,
    val kind: NoteKind = NoteKind.NOTE,
    val title: String = "",
    /** The text of a note. Always empty for a checklist: see [ChecklistItemEntity]. */
    val body: String = "",
    val color: Int = 0,
    val folderId: Long? = null,
    val pinned: Boolean = false,
    val locked: Boolean = false,
    val readOnly: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val archivedAt: Long? = null,
    val trashedAt: Long? = null,
    val cursor: Int = 0,
    /** Shows if the daily .txt export has the current text. null = not exported. */
    val exportKey: Int? = null,
)

/**
 * Normalized text for search (see SearchText). It is a different table, because a row that holds
 * the text two times can be larger than the 2 MB cursor window. The text is never read back.
 */
@Entity(
    tableName = "note_search",
    foreignKeys = [ForeignKey(NoteEntity::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)],
)
data class NoteSearchEntity(@PrimaryKey val noteId: Long, val text: String)

@Entity(
    tableName = "checklist_items",
    foreignKeys = [ForeignKey(NoteEntity::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId")],
)
data class ChecklistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: Long,
    val text: String,
    val checked: Boolean = false,
    /** Strikethrough that the user sets by hand. It is independent of the checkbox. */
    val struck: Boolean = false,
    /** 0 = none, 1 = low, 2 = medium, 3 = high. */
    val priority: Int = 0,
    val position: Int,
)

@Entity(
    tableName = "attachments",
    foreignKeys = [ForeignKey(NoteEntity::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId")],
)
data class AttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: Long,
    /** File name in the private pictures folder. */
    val fileName: String,
    val addedAt: Long,
)

@Entity(
    tableName = "reminders",
    foreignKeys = [ForeignKey(NoteEntity::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)],
)
data class ReminderEntity(
    @PrimaryKey val noteId: Long,
    /** First date and time as local time (ISO). The alarm follows the clock on the wall when the time zone changes. */
    val firstLocal: String,
    val repeat: Repeat = Repeat.NONE,
    /** Next alarm (epoch milliseconds), or null when the reminder is complete. */
    val nextAt: Long?,
    /** Alarm time after Snooze, or null. */
    val snoozedUntil: Long? = null,
    /** The last alarm, for the "missed" color in the list. */
    val firedAt: Long? = null,
)

@Entity(
    tableName = "note_versions",
    foreignKeys = [ForeignKey(NoteEntity::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId")],
)
data class NoteVersionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: Long,
    val savedAt: Long,
    val kind: NoteKind,
    val title: String,
    /** The note text, or the checklist items as JSON. */
    val content: String,
)

@Entity(tableName = "snippets")
data class SnippetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val position: Int = 0,
)

/** One row of the note list. It has only the start of the text, so that long notes stay fast. */
data class NoteListRow(
    val id: Long,
    val kind: NoteKind,
    val title: String,
    val preview: String,
    val color: Int,
    val folderId: Long?,
    val folderName: String?,
    val pinned: Boolean,
    val locked: Boolean,
    val readOnly: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val archivedAt: Long?,
    val trashedAt: Long?,
    val itemCount: Int,
    val checkedCount: Int,
    val pictureCount: Int,
    val reminderAt: Long?,
    val reminderFiredAt: Long?,
    val reminderRepeat: Repeat?,
)

data class FolderWithCount(
    @Embedded val folder: FolderEntity,
    @ColumnInfo(name = "noteCount") val noteCount: Int,
)
