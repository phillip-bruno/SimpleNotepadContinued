package com.wolfcola.simplenotepadcontinued.data

import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import androidx.test.core.app.ApplicationProvider
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NotesDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotesRepositoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val db = NotesDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private var time = 1_000_000_000_000L
    private val repo by lazy { NotesRepository(db.notes(), folder.root) { time } }

    @After fun close() = db.close()

    private fun note(title: String = "", body: String = "") = NoteContent(NoteKind.NOTE, title, body)
    private fun list(vararg items: String) = NoteContent(NoteKind.CHECKLIST, items = items.map { ItemContent(it) })
    private suspend fun found(query: String) = repo.search(query).first().map { it.id }

    @Test fun `search finds words in title, text and items`() = runBlocking {
        val a = repo.create(note("Café list", "Buy 100% juice"))
        val b = repo.create(list("Milk", "Crème brûlée"))
        assertEquals(listOf(a), found("CAFE"))
        assertEquals(listOf(a), found("juice cafe"))
        assertEquals(listOf(a), found("100%"))
        assertEquals(listOf(b), found("brulee"))
        assertEquals(emptyList<Long>(), found("%"  + "milk"))
        repo.save(b, list("Tea"))
        assertEquals(emptyList<Long>(), found("milk"))
    }

    @Test fun `a locked note hides its text`() = runBlocking {
        val id = repo.create(note("Bank", "secret 1234"))
        repo.setLocked(id, true)
        assertEquals("", repo.notes.first().single().preview)
        assertEquals(emptyList<Long>(), found("secret"))
        assertEquals(listOf(id), found("bank"))
        repo.save(id, note("Bank", "secret 5678"))
        assertEquals(emptyList<Long>(), found("5678"))
        repo.setLocked(id, false)
        assertEquals(listOf(id), found("5678"))
    }

    @Test fun `items keep their ids when the list changes`() = runBlocking {
        val id = repo.create(list("a", "b", "c"))
        val (_, first) = repo.load(id)!!
        val changed = first.copy(items = listOf(first.items[2], ItemContent("new"), first.items[0].copy(checked = true)))
        val ids = repo.save(id, changed)
        assertEquals(first.items[2].id, ids[0])
        assertEquals(first.items[0].id, ids[2])
        assertEquals(listOf("c", "new", "a"), repo.load(id)!!.second.items.map { it.text })
        val row = repo.notes.first().single()
        assertEquals(1 to 3, row.checkedCount to row.itemCount)
    }

    @Test fun `keeps ten versions with ten minutes between them`() = runBlocking {
        val id = repo.create(note(body = "v0"))
        repo.save(id, note(body = "v1"))
        repo.save(id, note(body = "v2")) // less than 10 minutes
        assertEquals(listOf("v0"), repo.dao.observeVersions(id).first().map { it.content })
        repeat(15) { time += NotesRepository.VERSION_INTERVAL_MS; repo.save(id, note(body = "w$it")) }
        val versions = repo.dao.observeVersions(id).first()
        assertEquals(10, versions.size)
        assertEquals("w13", versions.first().content)
    }

    @Test fun `trash is empty after 30 days`() = runBlocking {
        val old = repo.create(note("old")); val new = repo.create(note("new"))
        repo.trash(listOf(old))
        time += NotesRepository.TRASH_KEEP_MS
        repo.deleteOldTrash()
        assertNotNull(repo.load(old))
        repo.trash(listOf(new))
        time += 1
        repo.deleteOldTrash()
        assertNull(repo.load(old))
        assertNotNull(repo.load(new))
    }

    @Test fun `deletes only empty notes`() = runBlocking {
        val empty = repo.create(note(" ", "\n"))
        assertTrue(repo.removeIfEmpty(empty))
        assertNull(repo.load(empty))
        assertFalse(repo.removeIfEmpty(repo.create(note("x"))))
    }

    @Test fun `a note that the user cleared goes to the trash with its last text`() = runBlocking {
        val id = repo.create(note("Bank", "first"))
        repo.save(id, note("Bank", "second"))
        repo.save(id, note("Bank", "newest")) // less than 10 minutes, thus "second" is not a version
        repo.save(id, note("", ""))
        assertTrue(repo.removeIfEmpty(id))
        val (entity, content) = repo.load(id)!!
        assertNotNull(entity.trashedAt)
        assertEquals("Bank" to "newest", content.title to content.body)
        assertEquals(listOf(id), found("newest"))
    }

    @Test fun `a note that the user cleared in steps goes to the trash with all its text`() = runBlocking {
        val id = repo.create(note("Trip", "a"))
        repo.save(id, note("Trip", "a long text about the trip"))
        repo.save(id, note("Trip", "")) // the body goes first
        repo.save(id, note("", ""))
        assertTrue(repo.dao.observeVersions(id).first().any { it.content == "a long text about the trip" })
        assertTrue(repo.removeIfEmpty(id, note("Trip", "a long text about the trip")))
        assertEquals("a long text about the trip", repo.load(id)!!.second.body)
    }

    @Test fun `an empty note that is open again stays`() = runBlocking {
        val id = repo.create(note(""))
        repo.editorOpened(id); repo.editorOpened(id); repo.editorClosed(id)
        assertFalse(repo.removeIfEmpty(id))
        repo.editorClosed(id)
        assertTrue(repo.removeIfEmpty(id))
    }

    @Test fun `a save changes only the text`() = runBlocking {
        val id = repo.create(note("x", "a"))
        repo.trash(listOf(id)); repo.dao.setPinned(listOf(id), true)
        repo.save(id, note("x", "c"))
        val entity = repo.load(id)!!.first
        assertNotNull(entity.trashedAt); assertTrue(entity.pinned); assertEquals("c", entity.body)
    }

    @Test fun `a very long checklist can change`() = runBlocking {
        val id = repo.create(NoteContent(NoteKind.CHECKLIST, "Long", items = List(40_000) { ItemContent("item $it") }))
        val (_, all) = repo.load(id)!!
        repo.save(id, all.copy(items = all.items.drop(1)))
        assertEquals(39_999, repo.dao.itemIds(id).size)
    }

    @Test fun `text that does not fit is refused and not cut`() = runBlocking {
        val id = repo.create(note(body = "a".repeat(NotesRepository.MAX_CHARS - 10)))
        assertFalse(repo.appendText(id, "b".repeat(100)))
        assertTrue(repo.appendText(id, "b"))
    }

    @Test fun `a deleted folder keeps its notes`() = runBlocking {
        val folderId = repo.addFolder("Home", 2)
        val id = repo.create(note("x"), folderId)
        assertEquals(1, repo.folders.first().single().noteCount)
        repo.dao.deleteFolder(folderId)
        assertNull(repo.load(id)!!.first.folderId)
    }

    @Test fun `a note of 500000 characters can be read`() = runBlocking {
        val text = "あ".repeat(500_000)
        val id = repo.create(note(body = text))
        assertEquals(text, repo.load(id)!!.second.body)
    }

    @Test fun `order has pinned first and no color last`() = runBlocking {
        val none = repo.create(note("b")); val red = repo.create(note("C")); val pinned = repo.create(note("a"))
        repo.dao.setColor(listOf(red), 1); repo.dao.setPinned(listOf(pinned), true)
        val rows = repo.notes.first()
        assertEquals(listOf(pinned, red, none), rows.ordered(SortKey.COLOR, true).map { it.id })
        assertEquals(listOf(pinned, none, red), rows.ordered(SortKey.TITLE, true).map { it.id })
    }

    @Test fun `the reminder of an item stays after a save, a move and the restore of a version`() = runBlocking {
        val reminder = ItemReminder("2026-05-01T09:00", Repeat.WEEKLY, 5)
        val id = repo.create(NoteContent(NoteKind.CHECKLIST, items = listOf(ItemContent("Bins", reminder = reminder), ItemContent("Milk"))))
        val (_, first) = repo.load(id)!!
        assertEquals(listOf(reminder, null), first.items.map { it.reminder })

        val other = repo.create(list("Tea"))
        assertTrue(repo.appendItems(other, listOf(first.items[0])))
        assertEquals(listOf(null, reminder), repo.load(other)!!.second.items.map { it.reminder })

        // A change of only the reminder is a change, and the old one is in the version.
        time += NotesRepository.VERSION_INTERVAL_MS
        repo.save(id, first.copy(items = first.items.map { it.copy(reminder = null) }))
        assertNull(repo.load(id)!!.second.items[0].reminder)
        assertEquals(reminder, repo.dao.latestVersion(id)!!.toContent().items[0].reminder)
    }

    @Test fun `a widget adds an item at the end or above the checked items`() = runBlocking {
        val id = repo.create(NoteContent(NoteKind.CHECKLIST, items = listOf(ItemContent("a"), ItemContent("b", checked = true))))
        val before = db.notes().items(id).map { it.id }
        val reminder = ItemReminder("2099-01-01T09:00", Repeat.DAILY)
        assertTrue(repo.addItem(id, ItemContent("c", reminder = reminder), aboveChecked = true))
        assertTrue(repo.addItem(id, ItemContent("d"), aboveChecked = false))
        val items = db.notes().items(id)
        assertEquals(listOf("a", "c", "b", "d"), items.map { it.text })
        assertEquals(reminder, items[1].toContent().reminder)
        assertEquals(before, listOf(items[0].id, items[2].id))
        assertEquals(listOf(id), found("c"))
    }

    @Test fun `a widget cannot add an item to a note that the user cannot change`() = runBlocking {
        suspend fun refused(id: Long) = assertFalse(repo.addItem(id, ItemContent("x"), aboveChecked = false))
        refused(99)
        refused(repo.create(note("Text", "body")))
        val locked = repo.create(list("a")).also { repo.setLocked(it, true); refused(it) }
        repo.create(list("a")).also { db.notes().setReadOnly(it, true); refused(it) }
        repo.create(list("a")).also { repo.trash(listOf(it)); refused(it) }
        assertEquals(1, db.notes().items(locked).size)
    }
}
