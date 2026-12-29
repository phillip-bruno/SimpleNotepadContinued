package com.wolfcola.simplenotepadcontinued.data

import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteContentTest {
    @Test fun `lines become items and checks survive`() {
        val list = NoteContent(NoteKind.NOTE, "Shop", "milk\n\n[x] eggs\n[√] tea\n[ ] rice").toChecklist()
        assertEquals(listOf("milk" to false, "eggs" to true, "tea" to true, "rice" to false), list.items.map { it.text to it.checked })
        assertEquals("milk\n[x] eggs\n[x] tea\nrice", list.toNote().body)
        assertEquals("Shop", list.toNote().title)
    }

    @Test fun `a list that is all check marks is a checklist`() {
        assertTrue(NoteContent.looksLikeChecklist("[ ] a\n[x] b\n"))
        assertFalse(NoteContent.looksLikeChecklist("[ ] a\nb"))
        assertFalse(NoteContent.looksLikeChecklist(""))
    }

    @Test fun `json keeps all item fields`() {
        val items = listOf(ItemContent("a \"q\"\n", true, true, 3), ItemContent(""))
        assertEquals(items, ItemsJson.decode(ItemsJson.encode(items)))
    }

    @Test fun `json without a reminder is from version 1`() {
        assertEquals(listOf(ItemContent("Milk", checked = true)), ItemsJson.decode("""[{"text":"Milk","checked":true}]"""))
        val items = listOf(ItemContent("Bins", reminder = ItemReminder("2026-05-01T09:00", Repeat.WEEKLY, 5)))
        assertEquals(items, ItemsJson.decode(ItemsJson.encode(items)))
    }
}
