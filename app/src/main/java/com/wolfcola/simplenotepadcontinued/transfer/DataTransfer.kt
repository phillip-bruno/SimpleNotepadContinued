package com.wolfcola.simplenotepadcontinued.transfer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import com.wolfcola.simplenotepadcontinued.data.SettingsRepository
import com.wolfcola.simplenotepadcontinued.data.db.FolderEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteEntity
import com.wolfcola.simplenotepadcontinued.data.db.AttachmentEntity
import com.wolfcola.simplenotepadcontinued.data.db.ReminderEntity
import com.wolfcola.simplenotepadcontinued.data.db.SnippetEntity
import com.wolfcola.simplenotepadcontinued.data.toEntity
import com.wolfcola.simplenotepadcontinued.reminder.ReminderTimes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A .txt file that the user selected. */
class ImportFile(val name: String, val modified: Long, val bytes: ByteArray) {
    val isUnicode: Boolean by lazy { TextImport.decodeUnicode(bytes) != null }
}

data class ImportResult(val added: Int, val duplicates: Int, val empty: Int)

/** Backup, restore, and import and export of .txt files. All file access goes through folders and files that the user selects. */
class DataTransfer(
    private val context: Context,
    private val repository: NotesRepository,
    private val settings: SettingsRepository,
    private val picturesDir: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val openFolder: (Uri) -> DocumentFile? = { DocumentFile.fromTreeUri(context, it) },
) {
    private val dao = repository.dao
    private val lock = Mutex()

    // ---- Backup -------------------------------------------------------------------------------

    suspend fun snapshot(): BackupData = BackupData(
        createdAt = now(),
        folders = dao.folders().map { BackupFolder(it.id, it.name, it.color, it.position) },
        notes = dao.noteIds().mapNotNull { id ->
            val (n, content) = repository.load(id) ?: return@mapNotNull null
            BackupNote(
                n.uid, n.kind, n.title, n.body, content.items, n.color, n.folderId, n.pinned, n.locked, n.readOnly, n.createdAt, n.updatedAt,
                n.archivedAt, n.trashedAt, dao.attachments(id).map { it.fileName }, dao.reminder(id)?.let { BackupReminder(it.firstLocal, it.repeat, it.nextAt) },
            )
        },
        snippets = dao.snippets().map { it.text },
        settings = settings.settings.filterNotNull().first(),
    )

    /** Writes one backup into a file that the user selected. */
    suspend fun backupToFile(uri: Uri) = withContext(Dispatchers.IO) {
        val data = snapshot()
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
        stream.use { BackupCodec.write(data, picturesDir, it) }
        verify(uri, data)
    }

    /** Reads the new file again. A backup that nobody can read is worse than an error message. */
    private fun verify(uri: Uri, data: BackupData) {
        val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read the backup")
        if (stream.use { BackupCodec.read(it, null) }.notes.size != data.notes.size) throw BadBackupException("The backup is not complete")
    }

    /**
     * Makes a backup in the backup folder and stores the result in the settings.
     * @param onlyIfChanged true for the daily backup.
     */
    suspend fun backupToFolder(onlyIfChanged: Boolean): Boolean = lock.withLock {
        val s = settings.settings.filterNotNull().first()
        val folderUri = s.backupFolder ?: return false
        withContext(Dispatchers.IO) {
            try {
                val folder = folder(folderUri)
                val data = snapshot()
                val fingerprint = BackupCodec.fingerprint(data)
                if (onlyIfChanged && fingerprint == s.lastBackupFingerprint && s.lastBackupError == null) return@withContext true
                val name = "simple-notepad-${LocalDateTime.now().format(STAMP)}.zip"
                val file = folder.createFile("application/zip", name) ?: throw IOException("Cannot make a file in the folder")
                try {
                    val stream = context.contentResolver.openOutputStream(file.uri, "wt") ?: throw IOException("Cannot open the file")
                    stream.use { BackupCodec.write(data, picturesDir, it) }
                    verify(file.uri, data)
                } catch (e: Exception) {
                    file.delete()
                    throw e
                }
                val files = folder.listFiles().mapNotNull { f -> f.name?.let { it to f } }
                val old = BackupRotation.toDelete(files.map { it.first }, s.lastBackupNoteCount, data.notes.size).toSet()
                files.filter { it.first in old }.forEach { it.second.delete() }
                settings.updateNow {
                    it.copy(lastBackupAt = now(), lastBackupError = null, lastBackupNoteCount = data.notes.size, lastBackupFingerprint = fingerprint)
                }
                true
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "backup failed", e)
                settings.updateNow { it.copy(lastBackupError = e.message ?: e.javaClass.simpleName) }
                false
            }
        }
    }

    private fun folder(uri: String): DocumentFile =
        openFolder(Uri.parse(uri))?.takeIf { it.isDirectory && it.canWrite() } ?: throw IOException("The folder is not available")

    /** Keeps access to the folder after a restart of the phone. */
    fun keepAccess(uri: Uri) = context.contentResolver.takePersistableUriPermission(
        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
    )

    // ---- Restore ------------------------------------------------------------------------------

    suspend fun lockedCount(): Int = dao.lockedCount()

    /** Reads the backup. This changes no notes, so that the user can first see what it contains. */
    suspend fun open(uri: Uri): BackupData = withContext(Dispatchers.IO) {
        (context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the file")).use { BackupCodec.read(it, null) }
    }

    /**
     * Adds the notes of a backup. With [replace], all current notes go away first. Without it, only
     * notes that are not in the app are added. Returns the number of added notes.
     */
    suspend fun restore(uri: Uri, replace: Boolean): Int = lock.withLock {
        withContext(Dispatchers.IO) {
            // The pictures come first. If this fails, the notes did not change.
            val data = (context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the file")).use { BackupCodec.read(it, picturesDir) }
            val count = dao.restore(data, replace)
            if (replace) data.settings?.let { backup ->
                // Folder access belongs to this installation. Do not take it from the backup.
                settings.updateNow { current -> backup.withFilesOf(current) }
            }
            repository.cleanPictures()
            count
        }
    }

    private fun AppSettings.withFilesOf(c: AppSettings) = copy(
        backupFolder = c.backupFolder, lastBackupAt = c.lastBackupAt, lastBackupError = c.lastBackupError, lastBackupNoteCount = c.lastBackupNoteCount,
        lastBackupFingerprint = null, stickyNotes = emptyList(), exportFolder = c.exportFolder, lastExportAt = 0, backgroundFile = c.backgroundFile, customFontName = c.customFontName,
    )

    // ---- Import of .txt -----------------------------------------------------------------------

    suspend fun readFiles(uris: List<Uri>): List<ImportFile> = withContext(Dispatchers.IO) {
        uris.mapNotNull { DocumentFile.fromSingleUri(context, it) }.mapNotNull(::readFile)
    }

    /** All .txt files in a folder and its subfolders. */
    suspend fun readFolder(uri: Uri): List<ImportFile> = withContext(Dispatchers.IO) {
        val files = mutableListOf<DocumentFile>()
        fun scan(dir: DocumentFile, depth: Int) {
            for (f in dir.listFiles()) {
                if (files.size >= MAX_FILES) return
                if (f.isDirectory) { if (depth < 8) scan(f, depth + 1) } else if (f.name.orEmpty().endsWith(".txt", ignoreCase = true)) files += f
            }
        }
        openFolder(uri)?.let { scan(it, 0) }
        files.mapNotNull(::readFile)
    }

    private fun readFile(f: DocumentFile): ImportFile? = try {
        context.contentResolver.openInputStream(f.uri)?.use { ImportFile(f.name ?: "Note.txt", f.lastModified(), it.readNBytes(MAX_FILE_BYTES)) }
    } catch (e: IOException) {
        Log.w(TAG, "cannot read a file", e); null
    }

    suspend fun import(files: List<ImportFile>, charset: String, folderId: Long?): ImportResult = withContext(Dispatchers.IO) {
        val known = dao.noteIds().mapNotNull { repository.load(it)?.second }.mapTo(HashSet(), TextImport::duplicateKey)
        var added = 0; var duplicates = 0; var empty = 0
        for (file in files) {
            val content = TextImport.toContent(file.name, TextImport.decode(file.bytes, charset))
            when {
                content.copy(title = "").isBlank -> empty++
                !known.add(TextImport.duplicateKey(content)) -> duplicates++
                else -> { repository.create(content, folderId, createdAt = file.modified.takeIf { it > 0 } ?: now()); added++ }
            }
        }
        ImportResult(added, duplicates, empty)
    }

    // ---- Export of .txt -----------------------------------------------------------------------

    /**
     * Writes one .txt file for each note that changed after [since]. Locked notes are not exported,
     * unless the user asks for it. The same note always uses the same file.
     */
    suspend fun export(folderUri: Uri, includeLocked: Boolean, since: Long = 0): Int = withContext(Dispatchers.IO) {
        val folder = folder(folderUri.toString())
        val existing = folder.listFiles().mapNotNull { f -> f.name?.let { it to f } }
        var count = 0
        for (id in dao.noteIds()) {
            val (note, content) = repository.load(id) ?: continue
            if (note.trashedAt != null || note.updatedAt <= since || (note.locked && !includeLocked)) continue
            val name = TextImport.exportName(id, note.title)
            // The title can change. The number at the end finds the old file.
            existing.filter { " [$id].txt" in it.first }.forEach { it.second.delete() }
            val file = folder.createFile("text/plain", name) ?: throw IOException("Cannot make a file in the folder")
            (context.contentResolver.openOutputStream(file.uri, "wt") ?: throw IOException("Cannot open the file"))
                .use { it.write(content.toPlainText(withTitle = false).toByteArray()) }
            count++
        }
        count
    }

    suspend fun autoExport() {
        val s = settings.settings.filterNotNull().first()
        val folder = s.exportFolder ?: return
        val start = now()
        runCatching { export(Uri.parse(folder), includeLocked = false, since = s.lastExportAt) }
            .onSuccess { settings.updateNow { it.copy(lastExportAt = start) } }
            .onFailure { Log.w(TAG, "automatic export failed", it) }
    }

    private companion object {
        const val TAG = "DataTransfer"
        const val MAX_FILES = 5_000
        const val MAX_FILE_BYTES = 2 * 1024 * 1024
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")
    }
}

fun BackupNote.toEntity(folderId: Long?) = NoteEntity(
    uid = uid, kind = kind, title = title, body = body, color = color, folderId = folderId, pinned = pinned, locked = locked, readOnly = readOnly,
    createdAt = createdAt, updatedAt = updatedAt, archivedAt = archivedAt, trashedAt = trashedAt,
)

fun BackupNote.attachments(noteId: Long) = pictures.map { AttachmentEntity(noteId = noteId, fileName = it, addedAt = createdAt) }
/** A reminder that passed after the backup must not ring now. */
fun BackupNote.reminderFor(noteId: Long): ReminderEntity? {
    val r = reminder ?: return null
    val first = runCatching { LocalDateTime.parse(r.firstLocal) }.getOrNull() ?: return null
    val next = r.nextAt?.let { ReminderTimes.next(first, r.repeat, Instant.now(), ZoneId.systemDefault())?.toEpochMilli() }
    return ReminderEntity(noteId, r.firstLocal, r.repeat, next, firedAt = if (next == null) r.nextAt else null)
}
fun BackupNote.itemEntities() = items.map { it.toEntity(0) }
fun BackupFolder.toEntity() = FolderEntity(name = name, color = color, position = position)
fun snippetEntities(texts: List<String>) = texts.mapIndexed { i, t -> SnippetEntity(text = t, position = i) }
