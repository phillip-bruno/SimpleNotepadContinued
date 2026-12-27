package com.wolfcola.simplenotepadcontinued.transfer

import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotePrinterTest {
    @Test fun `a long note has more than one page and an empty note has one`() {
        val long = NotePrinter("x", NoteContent(NoteKind.NOTE, "Title", (1..200).joinToString("\n") { "Line $it" }))
        assertTrue(long.prepare(595, 842))
        assertFalse(long.prepare(595, 842))
        assertTrue("${long.pageCount}", long.pageCount in 4..6)
        val empty = NotePrinter("x", NoteContent(NoteKind.NOTE))
        empty.prepare(595, 842)
        assertEquals(1, empty.pageCount)
    }
}
