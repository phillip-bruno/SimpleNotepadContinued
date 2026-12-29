package com.wolfcola.simplenotepadcontinued.data.db

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver

@Database(
    entities = [
        NoteEntity::class, NoteSearchEntity::class, ChecklistItemEntity::class, FolderEntity::class,
        AttachmentEntity::class, ReminderEntity::class, ItemAlarmEntity::class, NoteVersionEntity::class, SnippetEntity::class,
    ],
    version = 2,
    // 2: reminders of checklist items, and days of the week for a weekly reminder.
    autoMigrations = [AutoMigration(1, 2)],
)
abstract class NotesDatabase : RoomDatabase() {
    abstract fun notes(): NotesDao

    companion object {
        const val FILE_NAME = "notes.db"

        /** There is no destructive fallback: an app update must never delete notes. */
        fun open(context: Context): NotesDatabase =
            Room.databaseBuilder<NotesDatabase>(context, FILE_NAME).setDriver(AndroidSQLiteDriver()).build()

        fun inMemory(context: Context): NotesDatabase =
            Room.inMemoryDatabaseBuilder<NotesDatabase>(context).setDriver(AndroidSQLiteDriver()).build()
    }
}
