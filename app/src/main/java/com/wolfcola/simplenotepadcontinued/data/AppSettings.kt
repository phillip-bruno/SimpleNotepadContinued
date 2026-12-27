package com.wolfcola.simplenotepadcontinued.data

import kotlinx.serialization.Serializable

enum class ThemeMode { SYSTEM, DAY, NIGHT }

enum class SortKey { UPDATED, CREATED, TITLE, COLOR }

enum class NoteFont { DEFAULT, SERIF, MONO, CUSTOM }

private inline fun <reified T : Enum<T>> parse(name: String, default: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: default

/** All settings. Enums are stored as text, so that an old version can read the file of a new version. */
@Serializable
data class AppSettings(
    // Appearance
    val theme: String = ThemeMode.SYSTEM.name,
    val pureBlack: Boolean = true,
    val dynamicColor: Boolean = true,
    val accentArgb: Long = 0xFFFFC94DL,
    val font: String = NoteFont.DEFAULT.name,
    /** The name that the user sees. The file itself is always fonts/custom.ttf. */
    val customFontName: String? = null,
    val textScale: Float = 1f,
    val ruledLines: Boolean = false,
    /** File name in the private "background" folder, or null. */
    val backgroundFile: String? = null,

    // List
    val sortKey: String = SortKey.UPDATED.name,
    val sortAscending: Boolean = false,
    val previewLines: Int = 2,
    val foldersEnabled: Boolean = true,
    val openFoldersOnStart: Boolean = false,
    val swipeActions: Boolean = true,

    // Editor
    val restoreCursor: Boolean = false,
    val showCounts: Boolean = false,
    val checkedToBottom: Boolean = false,
    val newItemButton: Boolean = true,

    // Privacy
    val appLock: Boolean = false,
    val hideInRecents: Boolean = false,

    /** Notes that stay in the status bar. */
    val stickyNotes: List<Long> = emptyList(),

    // Backup and export
    val backupFolder: String? = null,
    val lastBackupAt: Long? = null,
    val lastBackupError: String? = null,
    /** Notes in the last normal backup. After a sudden loss of notes, this number does not change. */
    val lastBackupNoteCount: Int = 0,
    /** The newest backup from before a sudden loss of notes, or null. */
    val lastGoodBackup: String? = null,
    val lastBackupFingerprint: String? = null,
    val exportFolder: String? = null,
) {
    val themeMode: ThemeMode get() = parse(theme, ThemeMode.SYSTEM)
    val sort: SortKey get() = parse(sortKey, SortKey.UPDATED)
    val noteFont: NoteFont get() = parse(font, NoteFont.DEFAULT)
}
