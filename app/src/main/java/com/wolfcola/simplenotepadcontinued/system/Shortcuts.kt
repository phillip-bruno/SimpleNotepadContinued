package com.wolfcola.simplenotepadcontinued.system

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.db.FolderEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow

/** Shortcuts to notes and folders on the home screen. */
class Shortcuts(private val context: Context) {
    private val manager = context.getSystemService(ShortcutManager::class.java)

    private fun build(id: String, label: String, icon: Int, intent: Intent) = ShortcutInfo.Builder(context, id)
        .setShortLabel(label.ifBlank { context.getString(R.string.untitled) }.take(40))
        .setIcon(Icon.createWithResource(context, icon)).setIntent(intent).build()

    private fun ofNote(id: Long, title: String, kind: NoteKind) = build(
        "note-$id", title, if (kind == NoteKind.NOTE) R.mipmap.ic_shortcut_note else R.mipmap.ic_shortcut_checklist, LaunchRequest.openNote(context, id),
    )

    private fun ofFolder(f: FolderEntity) = build("folder-${f.id}", f.name, R.mipmap.ic_shortcut_folder, LaunchRequest.openFolder(context, f.id))

    /** Android shows a dialog, and the user puts the shortcut on the home screen. */
    fun pinNote(id: Long, title: String, kind: NoteKind) { pin(ofNote(id, title, kind)) }
    fun pinFolder(folder: FolderEntity) { pin(ofFolder(folder)) }
    private fun pin(info: ShortcutInfo) { if (manager.isRequestPinShortcutSupported) manager.requestPinShortcut(info, null) }

    /** Corrects the names of the shortcuts, and turns off the shortcuts of deleted notes and folders. */
    fun sync(notes: List<NoteListRow>, folders: List<FolderEntity>) {
        val pinned = manager.pinnedShortcuts.filter { it.id.startsWith("note-") || it.id.startsWith("folder-") }
        if (pinned.isEmpty()) return
        val current = notes.filter { it.trashedAt == null }.map { ofNote(it.id, it.title, it.kind) } + folders.map(::ofFolder)
        val byId = current.associateBy { it.id }
        val (alive, gone) = pinned.partition { it.id in byId }
        // A note can come back from the trash.
        alive.filter { !it.isEnabled }.map { it.id }.let { if (it.isNotEmpty()) manager.enableShortcuts(it) }
        alive.filter { it.shortLabel != byId.getValue(it.id).shortLabel }.map { byId.getValue(it.id) }
            .let { if (it.isNotEmpty()) manager.updateShortcuts(it) }
        gone.filter { it.isEnabled }.map { it.id }
            .let { if (it.isNotEmpty()) manager.disableShortcuts(it, context.getString(R.string.shortcut_gone)) }
    }
}
