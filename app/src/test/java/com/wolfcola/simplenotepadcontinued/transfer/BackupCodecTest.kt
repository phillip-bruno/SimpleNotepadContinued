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

    @Test fun `rotation keeps seven backups, and all of them after a loss of notes`() {
        val names = (10..19).map { "simple-notepad-2026-01-$it-120000.zip" } + "holiday.zip"
        assertEquals(listOf("simple-notepad-2026-01-12-120000.zip", "simple-notepad-2026-01-11-120000.zip", "simple-notepad-2026-01-10-120000.zip"), BackupRotation.toDelete(names, null))
        // Many new backups after the loss do not push out the seven good ones.
        val more = names + (20..29).map { "simple-notepad-2026-01-$it-120000.zip" }
        val deleted = BackupRotation.toDelete(more, "simple-notepad-2026-01-19-120000.zip").map { it.substring(23, 25).toInt() }.toSet()
        assertEquals((10..12).toSet() + (20..22), deleted)
        assertTrue(BackupRotation.isLoss(100, 3)); assertTrue(!BackupRotation.isLoss(100, 50)); assertTrue(BackupRotation.isLoss(Int.MAX_VALUE, 5))
    }
}
