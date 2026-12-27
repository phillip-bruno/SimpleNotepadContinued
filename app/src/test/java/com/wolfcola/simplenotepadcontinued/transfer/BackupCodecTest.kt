package com.wolfcola.simplenotepadcontinued.transfer

import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupCodecTest {
    @get:Rule val folder = TemporaryFolder()
    private val note = BackupNote("a", NoteKind.CHECKLIST, "List", items = listOf(ItemContent("Milk ✓", true, priority = 2)), createdAt = 1, updatedAt = 2, pictures = listOf("p.jpg", "lost.jpg"))
    private val data = BackupData(notes = listOf(note), folders = listOf(BackupFolder(1, "Home")), snippets = listOf("Hello"))

    private fun write(d: BackupData = data): ByteArray {
        val pictures = File(folder.root, "in").apply { mkdirs() }
        File(pictures, "p.jpg").writeBytes(ByteArray(5000) { it.toByte() })
        return ByteArrayOutputStream().also { BackupCodec.write(d, pictures, it) }.toByteArray()
    }

    private fun zip(vararg entries: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    @Test fun `a backup keeps notes and pictures`() {
        val out = folder.newFolder("out")
        val read = BackupCodec.read(write().inputStream(), out)
        // The picture that was already lost is not in the result.
        assertEquals(data.copy(notes = listOf(note.copy(pictures = listOf("p.jpg")))), read)
        assertArrayEquals(File(folder.root, "in/p.jpg").readBytes(), File(out, "p.jpg").readBytes())
    }

    @Test fun `damaged files give an error`() {
        val good = write()
        val changed = good.clone().also { b -> for (i in good.size / 3 until good.size / 3 + 40) b[i] = (b[i] + 1).toByte() }
        listOf(ByteArray(0), "text".toByteArray(), good.copyOf(good.size / 3), changed, zip("x.txt" to "x"), zip("notes.json" to "{\"notes\": 5}")).forEachIndexed { i, bytes ->
            assertThrows("case $i", BadBackupException::class.java) { BackupCodec.read(bytes.inputStream(), null) }
        }
    }

    @Test fun `a backup from a newer version gives its own error`() {
        assertThrows(NewerBackupException::class.java) { BackupCodec.read(zip("notes.json" to "{\"formatVersion\": 99}").inputStream(), null) }
    }

    @Test fun `a file name cannot leave the pictures folder`() {
        val out = folder.newFolder("safe")
        BackupCodec.read(zip("notes.json" to "{}", "pictures/../evil.jpg" to "x", "pictures/a/b.jpg" to "x", "../evil2.jpg" to "x").inputStream(), out)
        assertFalse(File(folder.root, "evil.jpg").exists())
        assertFalse(File(folder.root, "evil2.jpg").exists())
        assertTrue(out.list()!!.isEmpty())
    }

    @Test fun `the fingerprint changes only with the notes`() {
        assertEquals(BackupCodec.fingerprint(data), BackupCodec.fingerprint(data.copy(createdAt = 99)))
        assertNotEquals(BackupCodec.fingerprint(data), BackupCodec.fingerprint(data.copy(snippets = emptyList())))
    }

    private fun day(day: Int, notes: Int) = BackupRotation.name("2026-01-${10 + day}-120000", notes)

    @Test fun `rotation keeps the seven newest backups`() {
        val names = (0..9).map { day(it, 100 + it) } + "holiday.zip"
        assertEquals(setOf(day(0, 100), day(1, 101), day(2, 102)), BackupRotation.toDelete(names).toSet())
    }

    @Test fun `new backups never push out the last good one`() {
        // Each day has one backup and one clean-up, as on a phone.
        fun run(vararg counts: Int) = counts.foldIndexed(emptyList<String>()) { i, files, notes -> (files + day(i, notes)).let { it - BackupRotation.toDelete(it).toSet() } }
        assertTrue(day(1, 100) in run(99, 100, *IntArray(20) { 3 }))
        // The user adds new notes after the loss.
        assertTrue(day(1, 100) in run(99, 100, *IntArray(20) { 30 + it * 3 }))
        // A second loss protects also the backup before it.
        val two = run(100, *IntArray(12) { 40 }, *IntArray(12) { 2 })
        assertTrue("$two", day(0, 100) in two && day(12, 40) in two)
        assertEquals(9, two.size)
    }
}
