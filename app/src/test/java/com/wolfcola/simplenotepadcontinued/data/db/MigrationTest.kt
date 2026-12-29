package com.wolfcola.simplenotepadcontinued.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.wolfcola.simplenotepadcontinued.data.ItemReminder
import com.wolfcola.simplenotepadcontinued.data.toContent
import com.wolfcola.simplenotepadcontinued.data.toEntity
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Opens a database of an earlier version with the current app. Room examines all tables after the migration. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    /** Makes the database file from the schema that Room wrote for [version]. */
    private fun create(version: Int, fill: SQLiteDatabase.() -> Unit) {
        val schema = Json.parseToJsonElement(File("schemas/${NotesDatabase::class.java.name}/$version.json").readText()).jsonObject["database"]!!.jsonObject
        val file = context.getDatabasePath(NotesDatabase.FILE_NAME).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (table in schema["entities"]!!.jsonArray.map { it.jsonObject }) {
                val name = table["tableName"]!!.jsonPrimitive.content
                val indices = table["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
                (listOf(table) + indices).forEach { db.execSQL(it["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", name)) }
            }
            schema["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.fill()
            db.version = version
        }
    }

    @Test fun `version 1 keeps all data`() = runBlocking {
        create(1) {
            execSQL("INSERT INTO notes (id, uid, kind, title, body, color, pinned, locked, readOnly, createdAt, updatedAt, cursor) VALUES (7, 'u', 'CHECKLIST', 'Shop', '', 3, 1, 0, 0, 5, 6, 0)")
            execSQL("INSERT INTO checklist_items (id, noteId, text, checked, struck, priority, position) VALUES (1, 7, 'Milk', 1, 0, 2, 0), (2, 7, 'Eggs', 0, 1, 0, 1)")
            execSQL("INSERT INTO reminders (noteId, firstLocal, repeat, nextAt, snoozedUntil, firedAt) VALUES (7, '2026-05-01T09:00', 'WEEKLY', 100, NULL, 50)")
        }
        val db = NotesDatabase.open(context)
        try {
            val dao = db.notes()
            assertEquals("Shop", dao.note(7)!!.title)
            assertEquals(
                listOf(
                    ChecklistItemEntity(1, 7, "Milk", checked = true, priority = 2, position = 0),
                    ChecklistItemEntity(2, 7, "Eggs", struck = true, position = 1),
                ),
                dao.items(7),
            )
            assertEquals(ReminderEntity(7, "2026-05-01T09:00", Repeat.WEEKLY, 100, firedAt = 50), dao.reminder(7))
            assertEquals(emptyList<ItemAlarmRow>(), dao.itemAlarms())

            // The new columns and the new table operate.
            val reminder = ItemReminder("2026-05-02T09:00", Repeat.WEEKLY, 3)
            dao.updateItems(listOf(dao.items(7)[0].toContent().copy(reminder = reminder).toEntity(7)))
            dao.putItemAlarm(ItemAlarmEntity(1, reminder.firstLocal, reminder.repeat, reminder.days, 200))
            assertEquals(reminder, dao.items(7).first { it.id == 1L }.toContent().reminder)
            assertEquals(200L, dao.listRow(7)!!.itemReminderAt)
            dao.deleteItems(listOf(1))
            assertNull(dao.itemAlarm(1))
            assertEquals(emptyList<ItemAlarmRow>(), dao.itemAlarms())
        } finally {
            db.close()
        }
    }
}
