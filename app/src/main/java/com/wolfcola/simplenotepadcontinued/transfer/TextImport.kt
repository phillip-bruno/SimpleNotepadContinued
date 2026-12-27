package com.wolfcola.simplenotepadcontinued.transfer

import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Reads .txt files of unknown origin. The old app could use different encodings and line ends. */
object TextImport {
    /** For files that are not Unicode. The user selects one of these and sees the result. */
    val CHARSETS: List<String> = listOf("windows-1252", "Shift_JIS", "windows-1251", "windows-1250", "EUC-KR", "GB18030", "Big5", "ISO-8859-1")
        .filter { Charset.isSupported(it) }

    const val MAX_CHARS = 500_000

    /** The text, or null if the file is not Unicode. */
    fun decodeUnicode(bytes: ByteArray): String? {
        fun starts(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
        return when {
            starts(0xEF, 0xBB, 0xBF) -> strict(bytes, 3, Charsets.UTF_8)
            starts(0xFF, 0xFE) -> strict(bytes, 2, Charsets.UTF_16LE)
            starts(0xFE, 0xFF) -> strict(bytes, 2, Charsets.UTF_16BE)
            else -> strict(bytes, 0, Charsets.UTF_8)
        }
    }

    private fun strict(bytes: ByteArray, skip: Int, charset: Charset): String? = try {
        charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, skip, bytes.size - skip)).toString()
    } catch (_: CharacterCodingException) {
        null
    }

    fun decode(bytes: ByteArray, charset: String): String = decodeUnicode(bytes) ?: String(bytes, Charset.forName(charset))

    private val EXPORT_ID = Regex(""" \[\d+]$""")
    private val NUMBER_NAME = Regex("""[\d\s._-]*""")

    /**
     * One file becomes one note. The file name is the title. If the name has only numbers, the title
     * stays empty, and the app shows the first line.
     */
    fun toContent(fileName: String, text: String): NoteContent {
        val name = fileName.replace(Regex("""\.(txt|text|md)$""", RegexOption.IGNORE_CASE), "").replace(EXPORT_ID, "").trim()
        val title = if (NUMBER_NAME.matches(name)) "" else name
        var body = text.replace("\r\n", "\n").replace('\r', '\n').replace("\u0000", "").take(MAX_CHARS)
        // Some apps write the title also as the first line.
        val first = body.substringBefore('\n').trim()
        if (title.isNotEmpty() && first.equals(title, ignoreCase = true)) body = body.substringAfter('\n', "").trimStart('\n')
        body = body.trimEnd()
        val note = NoteContent(NoteKind.NOTE, title, body)
        return if (NoteContent.looksLikeChecklist(body)) note.toChecklist() else note
    }

    /** Two notes with the same key have the same text. The title is not important. */
    fun duplicateKey(content: NoteContent): String = content.toPlainText(withTitle = false).filterNot { it.isWhitespace() }

    /** A file name for an export. The number makes the name unique and finds the file again. */
    fun exportName(id: Long, title: String): String {
        val safe = title.map { if (it in "\\/:*?\"<>|" || it.isISOControl()) ' ' else it }.joinToString("").trim().trim('.').take(60).trim()
        return "${safe.ifEmpty { "Note" }} [$id].txt"
    }
}
