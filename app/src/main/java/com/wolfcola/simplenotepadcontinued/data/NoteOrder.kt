package com.wolfcola.simplenotepadcontinued.data

import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import java.text.Collator

enum class NoteView { ACTIVE, ARCHIVE, TRASH }

/** Which notes of the ACTIVE view the user wants to see. */
sealed interface FolderFilter {
    data object All : FolderFilter
    data object NoFolder : FolderFilter
    data class One(val id: Long) : FolderFilter
}

fun List<NoteListRow>.inView(view: NoteView): List<NoteListRow> = filter {
    when (view) {
        NoteView.ACTIVE -> it.trashedAt == null && it.archivedAt == null
        NoteView.ARCHIVE -> it.trashedAt == null && it.archivedAt != null
        NoteView.TRASH -> it.trashedAt != null
    }
}

fun List<NoteListRow>.inFolder(filter: FolderFilter): List<NoteListRow> = when (filter) {
    FolderFilter.All -> this
    FolderFilter.NoFolder -> filter { it.folderId == null }
    is FolderFilter.One -> filter { it.folderId == filter.id }
}

/** Pinned notes are first. Notes without a color or a title are last, for each direction. */
fun List<NoteListRow>.ordered(key: SortKey, ascending: Boolean): List<NoteListRow> {
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    fun <T> direct(c: Comparator<T>) = if (ascending) c else c.reversed()
    val by: Comparator<NoteListRow> = when (key) {
        SortKey.UPDATED -> direct(compareBy { it.updatedAt })
        SortKey.CREATED -> direct(compareBy { it.createdAt })
        SortKey.TITLE -> compareBy<NoteListRow> { it.title.isBlank() }.then(direct(Comparator { a, b -> collator.compare(a.title, b.title) }))
        SortKey.COLOR -> compareBy<NoteListRow> { it.color == 0 }.then(direct(compareBy { it.color }))
    }
    return sortedWith(compareByDescending<NoteListRow> { it.pinned }.then(by).thenByDescending { it.updatedAt }.thenBy { it.id })
}
