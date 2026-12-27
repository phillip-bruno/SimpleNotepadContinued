package com.wolfcola.simplenotepadcontinued.data

import android.content.Context
import android.database.SQLException
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Size
import com.wolfcola.simplenotepadcontinued.data.db.AttachmentEntity
import com.wolfcola.simplenotepadcontinued.data.db.NotesDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max

/** Keeps copies of pictures in private storage. A copy has no location data, because the app draws it again. */
class PictureStore(private val context: Context, val dir: File, private val dao: NotesDao) {

    suspend fun add(noteId: Long, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val name = save(uri, MAX_SIZE, dir) ?: return@withContext false
        try {
            dao.insertAttachment(AttachmentEntity(noteId = noteId, fileName = name, addedAt = System.currentTimeMillis()))
            true
        } catch (_: SQLException) {
            // The note does not exist now, for example after "Delete forever" in a different window.
            file(name).delete()
            false
        }
    }

    /** Returns the name of the new file in [target], or null if the file is not a picture. */
    fun save(uri: Uri, maxSize: Int, target: File): String? = try {
        val bitmap = decode(ImageDecoder.createSource(context.contentResolver, uri), maxSize)
        val png = bitmap.hasAlpha()
        val name = "${UUID.randomUUID()}.${if (png) "png" else "jpg"}"
        val part = File(target, "$name.part")
        try {
            // compress() gives no exception if the storage is full. It returns false.
            val complete = part.outputStream().use { bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 88, it) }
            if (!complete || !part.renameTo(File(target, name))) throw IOException("Cannot write the picture")
        } finally {
            part.delete()
        }
        name
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    suspend fun remove(attachment: AttachmentEntity) {
        dao.deleteAttachment(attachment.id)
        withContext(Dispatchers.IO) { File(dir, attachment.fileName).delete() }
    }

    fun file(name: String) = File(dir, name)

    suspend fun load(name: String, maxSize: Int): Bitmap? = load(file(name), maxSize)

    suspend fun load(file: File, maxSize: Int): Bitmap? = withContext(Dispatchers.IO) {
        try { decode(ImageDecoder.createSource(file), maxSize) } catch (_: IOException) { null }
    }

    private fun decode(source: ImageDecoder.Source, maxSize: Int): Bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val size: Size = info.size
        val scale = maxSize.toFloat() / max(size.width, size.height)
        if (scale < 1f) decoder.setTargetSize((size.width * scale).toInt().coerceAtLeast(1), (size.height * scale).toInt().coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }

    companion object { const val MAX_SIZE = 2560 }
}

/** The file name that the user sees in the file picker. */
fun displayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull()
