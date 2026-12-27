package com.wolfcola.simplenotepadcontinued.system

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.wolfcola.simplenotepadcontinued.data.NoteFont
import com.wolfcola.simplenotepadcontinued.data.PictureStore
import com.wolfcola.simplenotepadcontinued.data.SettingsRepository
import com.wolfcola.simplenotepadcontinued.data.displayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** The font file and the background picture that the user selected. The app keeps its own copies. */
class NoteFiles(private val context: Context, private val settings: SettingsRepository, private val pictures: PictureStore) {
    private val fonts = File(context.filesDir, "fonts").apply { mkdirs() }
    private val fontFile = File(fonts, "custom.ttf")
    val backgrounds = File(context.filesDir, "background").apply { mkdirs() }

    /** Changes when the user selects a different file with the same name. */
    fun fontVersion(): Long = fontFile.lastModified()

    fun font(): FontFamily? = if (fontFile.isFile) runCatching { FontFamily(Font(fontFile)) }.getOrNull() else null

    /** Returns false if the file is not a font. */
    suspend fun importFont(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val part = File(fonts, "part")
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_FONT_BYTES + 1) } ?: return@withContext false
            if (bytes.size > MAX_FONT_BYTES || !isFont(bytes)) return@withContext false
            part.writeBytes(bytes)
            // An incorrect file must not replace a good font.
            if (runCatching { Typeface.Builder(part).build() }.getOrNull() == null || !part.renameTo(fontFile)) return@withContext false
            settings.update { it.copy(font = NoteFont.CUSTOM.name, customFontName = displayName(context, uri) ?: "Font") }
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } finally {
            part.delete()
        }
    }

    private fun isFont(b: ByteArray): Boolean {
        if (b.size < 12) return false
        val tag = String(b, 0, 4, Charsets.ISO_8859_1)
        return tag == "\u0000\u0001\u0000\u0000" || tag == "OTTO" || tag == "true" || tag == "ttcf"
    }

    suspend fun setBackground(uri: Uri?): Boolean {
        val name = uri?.let { withContext(Dispatchers.IO) { pictures.save(it, 1600, backgrounds) } ?: return false }
        settings.update { it.copy(backgroundFile = name) }
        withContext(Dispatchers.IO) { backgrounds.listFiles()?.forEach { if (it.name != name) it.delete() } }
        return true
    }

    private companion object { const val MAX_FONT_BYTES = 20 * 1024 * 1024 }
}
