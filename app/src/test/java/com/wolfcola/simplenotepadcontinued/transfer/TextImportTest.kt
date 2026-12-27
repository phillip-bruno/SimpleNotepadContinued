package com.wolfcola.simplenotepadcontinued.transfer

import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.charset.Charset

class TextImportTest {
    @Test fun `Unicode files are found with and without a byte order mark`() {
        val text = "Crème brûlée 日本語"
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertEquals(text, TextImport.decodeUnicode(text.toByteArray()))
        assertEquals(text, TextImport.decodeUnicode(bom + text.toByteArray()))
        assertEquals(text, TextImport.decodeUnicode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)))
        assertEquals(text, TextImport.decodeUnicode(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + text.toByteArray(Charsets.UTF_16BE)))
    }

    @Test fun `other encodings need a selection`() {
        val western = "Café".toByteArray(Charset.forName("windows-1252"))
        val japanese = "買い物".toByteArray(Charset.forName("Shift_JIS"))
        assertNull(TextImport.decodeUnicode(western))
        assertNull(TextImport.decodeUnicode(japanese))
        assertEquals("Café", TextImport.decode(western, "windows-1252"))
        assertEquals("買い物", TextImport.decode(japanese, "Shift_JIS"))
    }

    @Test fun `the file name becomes the title`() {
        assertEquals(NoteContent(NoteKind.NOTE, "Recipe", "Eggs\nMilk"), TextImport.toContent("Recipe.TXT", "Recipe\r\n\r\nEggs\r\nMilk\r\n"))
        assertEquals("", TextImport.toContent("1387362816.txt", "Hello").title)
        assertEquals("Recipe", TextImport.toContent("Recipe [1a2b3c4d].txt", "x").title)
    }

    @Test fun `lines with check marks become a checklist`() {
        val c = TextImport.toContent("Shop.txt", "[√] Milk\n[ ] Eggs\n")
        assertEquals(listOf(ItemContent("Milk", true), ItemContent("Eggs")), c.items)
    }

    @Test fun `an exported file name is safe and comes back as the title`() {
        val name = TextImport.exportName("1a2b3c4d-5e6f", "a/b: \"c\"?")
        assertEquals("a b   c [1a2b3c4d].txt", name)
        assertEquals("Note [1a2b3c4d].txt", TextImport.exportName("1a2b3c4d-5e6f", "..."))
    }
}
