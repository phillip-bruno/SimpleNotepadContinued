package com.wolfcola.simplenotepadcontinued.transfer

import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupFolder(val id: Long, val name: String, val color: Int = 0, val position: Int = 0)

@Serializable
data class BackupReminder(val firstLocal: String, val repeat: Repeat = Repeat.NONE, val nextAt: Long? = null, val days: Int = 0)

@Serializable
data class BackupNote(
    val uid: String,
    val kind: NoteKind,
    val title: String = "",
    val body: String = "",
    val items: List<ItemContent> = emptyList(),
    val color: Int = 0,
    val folderId: Long? = null,
    val pinned: Boolean = false,
    val locked: Boolean = false,
    val readOnly: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val archivedAt: Long? = null,
    val trashedAt: Long? = null,
    val pictures: List<String> = emptyList(),
    val reminder: BackupReminder? = null,
)

@Serializable
data class BackupData(
    val formatVersion: Int = FORMAT_VERSION,
    val createdAt: Long = 0,
    val folders: List<BackupFolder> = emptyList(),
    val notes: List<BackupNote> = emptyList(),
    val snippets: List<String> = emptyList(),
    val settings: AppSettings? = null,
) {
    companion object { const val FORMAT_VERSION = 1 }
}

/** The file is not a backup of this app, or it is damaged. */
class BadBackupException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** The file is from a newer version of the app. */
class NewerBackupException : IOException("The backup is from a newer version")

/** A backup is a ZIP file with notes.json and the pictures. A person can open and read it without this app. */
object BackupCodec {
    private const val JSON_NAME = "notes.json"
    private const val PICTURES = "pictures/"
    private const val MAX_JSON_BYTES = 256L * 1024 * 1024
    private const val MAX_PICTURE_BYTES = 64L * 1024 * 1024
    private val SAFE_NAME = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]{0,100}")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = false }

    fun write(data: BackupData, pictures: File, output: OutputStream) {
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_NAME))
            zip.write(encode(data).toByteArray())
            zip.closeEntry()
            data.notes.flatMap { it.pictures }.distinct().map { File(pictures, it) }.filter { it.isFile }.forEach { file ->
                zip.putNextEntry(ZipEntry(PICTURES + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun encode(data: BackupData) = json.encodeToString(BackupData.serializer(), data.copy(formatVersion = BackupData.FORMAT_VERSION))

    /** The same notes always give the same value. The daily backup uses it to find changes. */
    fun fingerprint(data: BackupData): String =
        MessageDigest.getInstance("SHA-256").digest(encode(data.copy(createdAt = 0, settings = null)).toByteArray())
            .joinToString("") { "%02x".format(it) }

    /**
     * Reads a full backup and puts the pictures in [pictures]. It reads each byte, thus the ZIP
     * checksums find a damaged file. Pass null for [pictures] to only examine the file.
     */
    fun read(input: InputStream, pictures: File?): BackupData {
        var data: BackupData? = null
        val found = HashSet<String>()
        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val picture = entry.name.removePrefix(PICTURES)
                    when {
                        entry.name == JSON_NAME -> data = decode(zip.readLimited(MAX_JSON_BYTES))
                        // A bad name, for example "../x", could write outside the pictures folder.
                        entry.name.startsWith(PICTURES) && SAFE_NAME.matches(picture) -> {
                            val bytes = zip.readLimited(MAX_PICTURE_BYTES)
                            found += picture
                            if (pictures != null) File(pictures, picture).writeBytes(bytes)
                        }
                    }
                }
            }
        } catch (e: ZipException) {
            throw BadBackupException("Damaged ZIP", e)
        } catch (e: java.io.EOFException) {
            throw BadBackupException("The file is not complete", e)
        }
        val result = data ?: throw BadBackupException("No $JSON_NAME")
        return result.copy(notes = result.notes.map { n -> n.copy(pictures = n.pictures.filter { it in found }) })
    }

    private fun decode(bytes: ByteArray): BackupData {
        val data = try {
            json.decodeFromString(BackupData.serializer(), bytes.decodeToString())
        } catch (e: SerializationException) {
            throw BadBackupException("Bad $JSON_NAME", e)
        } catch (e: IllegalArgumentException) {
            throw BadBackupException("Bad $JSON_NAME", e)
        }
        if (data.formatVersion > BackupData.FORMAT_VERSION) throw NewerBackupException()
        return data
    }

    private fun InputStream.readLimited(limit: Long): ByteArray {
        val bytes = readNBytes(limit.toInt() + 1)
        if (bytes.size > limit) throw BadBackupException("An entry is too large")
        return bytes
    }
}

/** Which old backups to delete. */
object BackupRotation {
    const val KEEP = 7
    private val NAME = Regex("""simple-notepad-\d{4}-\d{2}-\d{2}-\d{6}-(\d+)-notes\.zip""")

    fun name(stamp: String, notes: Int) = "simple-notepad-$stamp-$notes-notes.zip"

    /**
     * Keeps the newest backups. If many notes are lost, new backups must not push out the good ones.
     * Thus the last backup before each loss of more than half of the notes also stays, and the backup
     * with the most notes. The count is in the name, so that this is also correct after a new installation.
     */
    fun toDelete(names: List<String>): List<String> {
        val files = names.mapNotNull { n -> NAME.matchEntire(n)?.let { n to (it.groupValues[1].toLongOrNull() ?: 0) } }.sortedByDescending { it.first }
        val most = files.maxByOrNull { it.second }
        return files.filterIndexed { i, file ->
            i >= KEEP && file != most && files[i - 1].second * 2 >= file.second
        }.map { it.first }
    }
}
