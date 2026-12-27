package com.wolfcola.simplenotepadcontinued.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.wolfcola.simplenotepadcontinued.MainActivity
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind

/** What a widget, shortcut, tile, notification or a different app asks the app to open. */
sealed interface LaunchRequest {
    data class OpenNote(val id: Long) : LaunchRequest
    data class OpenFolder(val id: Long) : LaunchRequest
    data class NewNote(val kind: NoteKind, val folderId: Long? = null) : LaunchRequest

    companion object {
        private const val SCHEME = "notepad"
        const val NEW_NOTE = "com.wolfcola.simplenotepadcontinued.NEW_NOTE"
        const val NEW_CHECKLIST = "com.wolfcola.simplenotepadcontinued.NEW_CHECKLIST"

        /** The data makes each intent different. If not, Android uses one PendingIntent for all notes. */
        private fun intent(context: Context, action: String, data: String) = Intent(context, MainActivity::class.java)
            .setAction(action).setData(Uri.parse("$SCHEME:$data"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        fun openNote(context: Context, id: Long) = intent(context, Intent.ACTION_VIEW, "note/$id")
        fun openFolder(context: Context, id: Long) = intent(context, Intent.ACTION_VIEW, "folder/$id")
        fun newNote(context: Context, kind: NoteKind, folderId: Long? = null) =
            intent(context, if (kind == NoteKind.NOTE) NEW_NOTE else NEW_CHECKLIST, "new/${folderId ?: 0}")

        fun of(intent: Intent): LaunchRequest? {
            val (what, id) = intent.data?.takeIf { it.scheme == SCHEME }?.schemeSpecificPart?.split('/')
                ?.let { it.first() to it.getOrNull(1)?.toLongOrNull() } ?: (null to null)
            return when (intent.action) {
                NEW_NOTE -> NewNote(NoteKind.NOTE, id?.takeIf { it > 0 })
                NEW_CHECKLIST -> NewNote(NoteKind.CHECKLIST, id?.takeIf { it > 0 })
                Intent.ACTION_VIEW -> if (id == null) null else when (what) {
                    "note" -> OpenNote(id)
                    "folder" -> OpenFolder(id)
                    else -> null
                }
                else -> null
            }
        }
    }
}
