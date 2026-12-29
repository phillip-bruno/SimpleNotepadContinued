package com.wolfcola.simplenotepadcontinued.data

import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * When an item rings. This is only what the user selected. It is part of the item, so that undo, versions,
 * backups and a move to a different list keep it. The state of the alarm is in ItemAlarmEntity.
 */
@Serializable
data class ItemReminder(
    /** First date and time as local time (ISO). */
    val firstLocal: String,
    val repeat: Repeat = Repeat.NONE,
    /** Days of the week for [Repeat.WEEKLY], see WeekDays. 0 = the day of the first date. */
    val days: Int = 0,
)

/** One checklist item without its database row. */
@Serializable
data class ItemContent(
    val text: String,
    val checked: Boolean = false,
    val struck: Boolean = false,
    val priority: Int = 0,
    val reminder: ItemReminder? = null,
    /** Database id, or 0 for a new item. Versions and backups do not use it. */
    @kotlinx.serialization.Transient val id: Long = 0,
    /** Identity in the editor, so that undo and reorder keep the correct row. */
    @kotlinx.serialization.Transient val key: Long = 0,
)

/** All that the user can edit in a note. Undo, versions and conversion use this type. */
data class NoteContent(
    val kind: NoteKind,
    val title: String = "",
    val body: String = "",
    val items: List<ItemContent> = emptyList(),
) {
    /** Characters in all the text. */
    val length: Int get() = title.length + body.length + items.sumOf { it.text.length }

    val isBlank: Boolean get() = title.isBlank() && body.isBlank() && items.all { it.text.isBlank() }

    /** Compares only what the user sees. Database ids and row keys are not important. */
    fun sameAs(other: NoteContent): Boolean =
        kind == other.kind && title == other.title && body == other.body && items.size == other.items.size &&
            items.zip(other.items).all { (a, b) -> a.plain() == b.plain() }

    fun toChecklist(): NoteContent = if (kind == NoteKind.CHECKLIST) this else copy(
        kind = NoteKind.CHECKLIST,
        body = "",
        items = body.lines().filter { it.isNotBlank() }.map(::parseItem),
    )

    fun toNote(): NoteContent = if (kind == NoteKind.NOTE) this else copy(
        kind = NoteKind.NOTE,
        body = items.joinToString("\n") { if (it.checked) "$CHECKED ${it.text}" else it.text },
        items = emptyList(),
    )

    /** Plain text for share, print and .txt export. */
    fun toPlainText(withTitle: Boolean): String = buildString {
        if (withTitle && title.isNotBlank()) append(title).append("\n\n")
        if (kind == NoteKind.NOTE) append(body)
        else append(items.joinToString("\n") { "${if (it.checked) CHECKED else UNCHECKED} ${it.text}" })
    }

    companion object {
        const val CHECKED = "[x]"
        const val UNCHECKED = "[ ]"

        /** The old app wrote [√] in widgets. Accept the usual check marks at the start of a line. */
        private val MARK = Regex("""^\s*(?:[-*]\s*)?\[([ xX√✓✔]?)]\s?""")

        fun parseItem(line: String): ItemContent {
            val mark = MARK.find(line) ?: return ItemContent(line.trim())
            return ItemContent(line.substring(mark.range.last + 1).trim(), checked = mark.groupValues[1].isNotBlank())
        }

        /** True if every line that has text starts with a check mark. */
        fun looksLikeChecklist(text: String): Boolean =
            text.lines().filter { it.isNotBlank() }.let { lines -> lines.isNotEmpty() && lines.all { MARK.containsMatchIn(it) } }
    }
}

private fun ItemContent.plain() = copy(id = 0, key = 0)

object ItemsJson {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(ItemContent.serializer())
    fun encode(items: List<ItemContent>): String = json.encodeToString(serializer, items)
    fun decode(text: String): List<ItemContent> = json.decodeFromString(serializer, text)
}
