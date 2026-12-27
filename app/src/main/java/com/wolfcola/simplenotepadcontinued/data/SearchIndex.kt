package com.wolfcola.simplenotepadcontinued.data

import com.wolfcola.simplenotepadcontinued.data.db.ChecklistItemEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteEntity
import com.wolfcola.simplenotepadcontinued.text.SearchText

object SearchIndex {
    /** A locked note is found only by its title. If not, a search could show what the hidden text contains. */
    fun textOf(note: NoteEntity, items: List<ChecklistItemEntity>): String = SearchText.normalize(
        buildString {
            append(note.title)
            if (note.locked) return@buildString
            append('\n').append(note.body)
            items.forEach { append('\n').append(it.text) }
        },
    )
}
