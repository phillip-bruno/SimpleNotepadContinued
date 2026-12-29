package com.wolfcola.simplenotepadcontinued.transfer

import com.wolfcola.simplenotepadcontinued.data.ItemReminder
import android.app.Application
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.test.core.app.ApplicationProvider
import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.data.db.SnippetEntity
import com.wolfcola.simplenotepadcontinued.data.db.ReminderEntity
import com.wolfcola.simplenotepadcontinued.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
class DataTransferTest {
    @get:Rule val temp = TemporaryFolder()
    private val app = TestApp()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val dao = app.repo.dao
    private val transfer = DataTransfer(context, app.repo, app.container.settings, app.container.picturesDir, openFolder = { DocumentFile.fromFile(File(it.path!!)) })

    @Before fun settings() = app.settings()

    private fun fill() = runBlocking {
        val home = app.repo.addFolder("Home", 3)
        val a = app.note("Bank", "secret 1234", home)
        app.repo.setLocked(a, true)
        val b = app.checklist("Shop", "Milk", "x Eggs")
        dao.setPinned(listOf(b), true)
        dao.putReminder(ReminderEntity(b, LocalDateTime.now().plusDays(3).toString(), Repeat.WEEKLY, 5))
        dao.putSnippet(SnippetEntity(text = "Best regards"))
        val c = app.note("Old", "x"); app.repo.trash(listOf(c))
    }

    @Test fun `restore brings everything back`() = runBlocking {
        fill()
        val before = transfer.snapshot()
        val file = Uri.fromFile(temp.newFile("b.zip"))
        transfer.backupToFile(file)
        app.repo.deleteForever(dao.noteIds()); dao.deleteAllFolders(); dao.deleteAllSnippets()
        app.note("New", "stays or goes")

        assertEquals(3, transfer.restore(file, replace = false))
        assertEquals(4, dao.noteCount())
        // A second restore finds the same notes and adds nothing.
        assertEquals(0, transfer.restore(file, replace = false))
        assertEquals(1, dao.folders().size)

        assertEquals(3, transfer.restore(file, replace = true))
        val after = transfer.snapshot()
        fun plain(d: BackupData) = d.notes.map { n -> n.copy(folderId = null, reminder = null, items = n.items.map { ItemContent(it.text, it.checked) }) }
        assertEquals(plain(before), plain(after))
        assertEquals(after.folders.single().id, after.notes.first { it.title == "Bank" }.folderId)
        assertEquals(before.snippets, after.snippets)
        assertTrue(after.notes.first { it.title == "Shop" }.reminder!!.nextAt!! > System.currentTimeMillis())
        // The text of the locked note is still not in the search.
        assertTrue(app.repo.search("secret").first().isEmpty())
    }

    @Test fun `a damaged backup does not change the notes`() = runBlocking {
        fill()
        val file = temp.newFile("bad.zip").apply { writeText("not a zip") }
        assertTrue(runCatching { transfer.restore(Uri.fromFile(file), replace = true) }.exceptionOrNull() is BadBackupException)
        assertEquals(3, dao.noteCount())
    }

    @Test fun `the daily backup writes only after a change and reports a failure`() = runBlocking {
        fill()
        val dir = temp.newFolder("backups")
        app.settings { it.copy(backupFolder = Uri.fromFile(dir).toString()) }
        assertTrue(transfer.backupToFolder(onlyIfChanged = true))
        assertTrue(transfer.backupToFolder(onlyIfChanged = true))
        assertEquals(1, dir.list()!!.size)
        assertNotNull(app.container.settings.settings.value!!.lastBackupAt)

        app.settings { it.copy(backupFolder = Uri.fromFile(File(dir, "gone")).toString()) }
        assertFalse(transfer.backupToFolder(onlyIfChanged = true))
        assertNotNull(app.container.settings.settings.value!!.lastBackupError)
    }

    @Test fun `import adds each note one time`() = runBlocking {
        val files = listOf(
            ImportFile("Bread.txt", 1_500_000_000_000, "Flour\nWater".toByteArray()), ImportFile("Copy.txt", 0, "Flour\r\nWater\r\n".toByteArray()),
            ImportFile("Empty.txt", 0, ByteArray(0)),
        )
        assertEquals(ImportResult(1, 1, 1), transfer.import(files, "windows-1252", null))
        assertEquals(ImportResult(0, 2, 1), transfer.import(files, "windows-1252", null))
        val note = app.repo.notes.first().single()
        assertEquals("Bread", note.title)
        assertEquals(1_500_000_000_000, note.createdAt)
    }

    @Test fun `export skips locked notes and follows a new title`() = runBlocking {
        fill()
        val dir = temp.newFolder("text")
        val uri = Uri.fromFile(dir)
        assertEquals(1, transfer.export(uri, includeLocked = false))
        val shop = app.repo.notes.first().first { it.title == "Shop" }.id
        assertEquals("[ ] Milk\n[x] Eggs", dir.listFiles()!!.single { it.name.startsWith("Shop${code(shop)}") }.readText())
        app.repo.save(shop, NoteContent(NoteKind.CHECKLIST, "Market", items = listOf(ItemContent("Milk"))))
        assertEquals(2, transfer.export(uri, includeLocked = true))
        assertEquals(setOf("Market${code(shop)}", "Bank${code(1)}"), dir.list()!!.map { it.replace(".txt.txt", ".txt") }.toSet())
        assertNull(dao.note(99))
    }

    private fun code(id: Long) = runBlocking { TextImport.exportCode(dao.note(id)!!.uid) }
    private fun File.names() = list()!!.map { it.replace(".txt.txt", ".txt") }.toSet()

    @Test fun `the daily export finds each change and removes the file of a locked note`() = runBlocking {
        val dir = temp.newFolder("daily"); val uri = Uri.fromFile(dir)
        File(dir, "Other phone [1].txt").writeText("keep")
        val a = app.note("A", "one"); val b = app.note("B", "two")
        assertEquals(2, transfer.export(uri, false, daily = true))
        assertEquals(0, transfer.export(uri, false, daily = true))
        // An import keeps the old date of the file.
        val old = app.repo.create(NoteContent(NoteKind.NOTE, "Old", "x"), createdAt = 1)
        assertEquals(1, transfer.export(uri, false, daily = true))
        app.repo.setLocked(b, true)
        assertEquals(0, transfer.export(uri, false, daily = true))
        assertEquals(setOf("Other phone [1].txt", "A${code(a)}", "Old${code(old)}"), dir.names())
        app.repo.setLocked(b, false)
        assertEquals(1, transfer.export(uri, false, daily = true))
        assertTrue("B${code(b)}" in dir.names())
    }

    @Test fun `a file that is too large is not imported and not cut`() = runBlocking {
        val files = listOf(ImportFile("Big.txt", 0, ByteArray(600_000) { 'a'.code.toByte() }), ImportFile("Small.txt", 0, "x".toByteArray()))
        assertEquals(ImportResult(1, 0, 0, listOf("Big.txt")), transfer.import(files, "windows-1252", null))
    }

    @Test fun `a folder with more than seven backups loses only the oldest`() = runBlocking {
        val dir = temp.newFolder("rotation")
        app.note("Note", "x")
        (1..9).forEach { File(dir, BackupRotation.name("2021-01-0$it-000000", 1)).writeText("") }
        app.settings { it.copy(backupFolder = Uri.fromFile(dir).toString()) }
        assertTrue(transfer.backupToFolder(onlyIfChanged = false))
        val names = dir.list()!!.toList()
        assertTrue("$names", names.none { "2021-01-01" in it || "2021-01-02" in it } && names.any { "2021-01-09" in it })
    }

    @Test fun `a backup keeps the reminders of items and the days of the week`() = runBlocking {
        val reminder = ItemReminder("2026-05-01T09:00", Repeat.WEEKLY, 5)
        val id = app.repo.create(NoteContent(NoteKind.CHECKLIST, "Home", items = listOf(ItemContent("Bins", reminder = reminder), ItemContent("Milk"))))
        dao.putReminder(ReminderEntity(id, "2026-05-01T09:00", Repeat.WEEKLY, 5, repeatDays = 3))
        val file = Uri.fromFile(temp.newFile("r.zip"))
        transfer.backupToFile(file)
        transfer.restore(file, replace = true)
        val new = dao.noteIds().single()
        assertEquals(listOf(reminder, null), app.content(new)!!.items.map { it.reminder })
        assertEquals(3, dao.reminder(new)!!.repeatDays)
        app.container.reminders.rescheduleAll()
        assertTrue(dao.itemAlarms().single().alarm!!.nextAt!! > System.currentTimeMillis())
    }
}
