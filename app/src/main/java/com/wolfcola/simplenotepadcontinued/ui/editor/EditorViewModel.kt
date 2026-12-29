package com.wolfcola.simplenotepadcontinued.ui.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.ItemReminder
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import com.wolfcola.simplenotepadcontinued.data.db.NoteEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteVersionEntity
import com.wolfcola.simplenotepadcontinued.data.toContent
import com.wolfcola.simplenotepadcontinued.text.SearchText
import com.wolfcola.simplenotepadcontinued.text.UndoHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One row of the checklist editor. */
class ItemRow(val key: Long, item: ItemContent) {
    var id by mutableStateOf(item.id)
    val text = TextFieldState(item.text, TextRange(item.text.length))
    var checked by mutableStateOf(item.checked)
    var struck by mutableStateOf(item.struck)
    var priority by mutableIntStateOf(item.priority)
    var reminder by mutableStateOf(item.reminder)

    fun content() = ItemContent(text.text.toString(), checked, struck, priority, reminder, id = id, key = key)
}

/**
 * Owns the text while the note is open. The database never writes into an open text field, thus
 * the cursor cannot jump. The text goes to the database a short time after each change.
 *
 * @param appScope lives longer than this object, so that the last save is always complete.
 */
class EditorViewModel(
    val noteId: Long,
    private val repository: NotesRepository,
    private val settings: StateFlow<AppSettings?>,
    private val appScope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    val note: StateFlow<NoteEntity?> = repository.dao.observeNote(noteId).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var loaded by mutableStateOf(false)
        private set
    /** True if the note does not exist, for example after "Delete forever" in a different window. */
    var missing by mutableStateOf(false)
        private set

    var kind by mutableStateOf(NoteKind.NOTE)
        private set
    val title = TextFieldState()
    val body = TextFieldState()
    val rows = mutableStateListOf<ItemRow>()

    /** The row that must get the keyboard focus. */
    var focusKey by mutableStateOf<Long?>(null)

    private var nextKey = 1L
    private var history = newHistory(NoteContent(NoteKind.NOTE))
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    private var saved = NoteContent(NoteKind.NOTE)
    private var watcher: Job? = null

    /** The result of the voice input can arrive before the text is loaded, if Android stopped the app. */
    private val pendingInserts = mutableListOf<String>()

    /** True after a change that would make the note too long. The change was not made. */
    var tooLong by mutableStateOf(false)

    private fun newHistory(content: NoteContent) = UndoHistory(
        content, maxWeight = 5_000_000, weight = { c -> c.title.length + c.body.length + c.items.sumOf { it.text.length + 50 } }, now = now,
    )

    /** The longest text while this editor is open. */
    private var longest: NoteContent? = null

    init {
        repository.editorOpened(noteId)
        viewModelScope.launch {
            merge(repository.dao.observeNote(noteId).onEach { if (it == null) missing = true }, repository.dao.observeItems(noteId))
                .conflate().collect { refresh() }
        }
    }

    /** Loads the note. The screen calls this only when the user can see the text (see the note lock). */
    fun load() {
        if (loaded || watcher != null) return
        watcher = viewModelScope.launch {
            // The user can close the note and open it again before the last save is complete.
            repository.saves.await(noteId)
            val (note, content) = repository.load(noteId) ?: run { missing = true; return@launch }
            show(content)
            val cursor = if (settings.value?.restoreCursor == true) note.cursor else content.body.length
            body.edit { selection = TextRange(cursor.coerceIn(0, length)) }
            saved = content()
            history = newHistory(saved)
            loaded = true
            pendingInserts.forEach(::insert)
            pendingInserts.clear()
            launch { autosave() }
            snapshotFlow { content() }.collect { onContent(it) }
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun autosave() = snapshotFlow { content() }.debounce(SAVE_DELAY_MS).collect { flush() }

    private fun onContent(content: NoteContent) {
        if (content.length > (longest?.length ?: 0)) longest = content
        rows.firstOrNull { '\n' in it.text.text }?.let { splitRow(it); return }
        // After a save, new rows get a database id. That is not a change by the user.
        if (content.withoutIds() == history.current.withoutIds()) history.amend(content)
        else history.record(content, mergeable = sameStructure(content, history.current))
        updateUndo()
    }

    private fun NoteContent.withoutIds() = copy(items = items.map { it.copy(id = 0) })

    /** Typing changes only the text. All other changes must be separate undo steps. */
    private fun sameStructure(a: NoteContent, b: NoteContent) = a.kind == b.kind && a.items.size == b.items.size &&
        a.items.zip(b.items).all { (x, y) -> x.copy(text = "", id = 0) == y.copy(text = "", id = 0) }

    private fun updateUndo() { canUndo = history.canUndo; canRedo = history.canRedo }

    fun content() = NoteContent(kind, title.text.toString(), body.text.toString(), rows.map { it.content() })

    private fun show(content: NoteContent) {
        kind = content.kind
        title.replaceWith(content.title)
        body.replaceWith(content.body)
        val old = rows.associateBy { it.key }
        val new = content.items.map { item ->
            old[item.key]?.also {
                it.text.replaceWith(item.text); it.checked = item.checked; it.struck = item.struck; it.priority = item.priority
                it.reminder = item.reminder
            } ?: newRow(item)
        }
        rows.clear()
        rows.addAll(new)
    }

    private fun newRow(item: ItemContent): ItemRow {
        // Undo can bring back a row that has a key. Keep that key, so that redo finds the row again.
        val key = if (item.key != 0L) item.key else NEW_KEYS + nextKey++
        return ItemRow(key, item)
    }

    // ---- Save ---------------------------------------------------------------------------------

    /** Saves now if there are changes. */
    suspend fun flush(forceVersion: Boolean = false) {
        if (!loaded) return
        val content = content()
        if (!content.sameAs(saved)) {
            val ids = repository.save(noteId, content, forceVersion)
            saved = content
            // New rows get their database ids, so that the next save updates them.
            content.items.zip(ids).forEach { (item, id) -> rows.firstOrNull { it.key == item.key }?.id = id }
        }
    }

    /** The app goes to the background or the editor closes. */
    fun onStop() {
        repository.saves.track(noteId, appScope.launch(Dispatchers.Main.immediate) { saveAll() })
    }

    private suspend fun saveAll() {
        if (!loaded) return
        val cursor = body.selection.start
        flush()
        repository.dao.setCursor(noteId, cursor)
    }

    /** A widget or the share window can change an open note. If the user also typed, the text of the user stays. */
    private suspend fun refresh() {
        if (!loaded) return
        val (_, stored) = repository.load(noteId) ?: return
        if (content().sameAs(saved) && !stored.sameAs(saved)) { saved = stored; replaceContent(stored) }
    }

    /** The editor closes. An empty note is not kept. */
    override fun onCleared() {
        repository.editorClosed(noteId)
        val save = appScope.launch(Dispatchers.Main.immediate) { saveAll() }
        repository.saves.track(noteId, save)
        if (loaded) appScope.launch {
            save.join()
            // A new note with only a picture is not empty.
            repository.pictureCopies.await(noteId)
            repository.removeIfEmpty(noteId, longest)
        }
    }

    // ---- Undo ---------------------------------------------------------------------------------

    fun undo() { history.undo()?.let(::showFromHistory) }
    fun redo() { history.redo()?.let(::showFromHistory) }

    private fun showFromHistory(content: NoteContent) {
        show(content)
        history.amend(content())
        updateUndo()
    }

    /** Replaces all text as one undo step: conversion, an earlier version, find and replace. */
    fun replaceContent(content: NoteContent) {
        if (content.body.length > NotesRepository.MAX_CHARS) { tooLong = true; return }
        show(content)
        history.record(content(), mergeable = false)
        updateUndo()
    }

    /** The text before the restore becomes a version, so that the user can go back. */
    fun restoreVersion(version: NoteVersionEntity) {
        viewModelScope.launch {
            flush()
            replaceContent(version.toContent())
            flush(forceVersion = true)
        }
    }

    /** Replaces one place in the note text. */
    fun replaceAt(range: IntRange, with: String) = replaceContent(content().let { it.copy(body = it.body.replaceRange(range, with)) })

    /** Replaces [find] in all the text. It finds the same places as the search: "cafe" also finds "Café". */
    fun replaceAll(find: String, with: String): Int {
        var count = 0
        fun String.replaced(): String {
            val hits = SearchText.findAll(this, listOf(SearchText.normalize(find.trim())))
            count += hits.size
            return hits.sortedByDescending { it.first }.fold(this) { text, hit -> text.replaceRange(hit, with) }
        }
        val c = content()
        val new = c.copy(body = c.body.replaced(), items = c.items.map { it.copy(text = it.text.replaced()) })
        if (count > 0) replaceContent(new)
        return count
    }

    fun setLocked(locked: Boolean) {
        viewModelScope.launch {
            // Save first. The lock changes the search text, and it must not use an old text.
            flush()
            repository.setLocked(noteId, locked)
        }
    }

    // ---- Note ---------------------------------------------------------------------------------

    fun convert() {
        val content = content()
        replaceContent(if (kind == NoteKind.NOTE) content.toChecklist() else content.toNote())
    }

    /** Inserts text at the cursor of the note, or as a new item of a checklist. */
    fun insert(text: String) {
        if (!loaded) { pendingInserts += text; return }
        if (body.text.length + text.length > NotesRepository.MAX_CHARS) { tooLong = true; return }
        if (kind == NoteKind.CHECKLIST) {
            text.lines().filter { it.isNotBlank() }.forEach { rows.add(newRow(ItemContent(it.trim()))) }
        } else {
            body.edit {
                val at = selection
                replace(at.min, at.max, text)
                selection = TextRange(at.min + text.length)
            }
        }
    }

    // ---- Checklist ----------------------------------------------------------------------------

    fun addRow(after: ItemRow? = null, text: String = "") {
        val row = newRow(ItemContent(text))
        val index = after?.let { rows.indexOf(it) + 1 } ?: firstCheckedIndex()
        rows.add(index.coerceIn(0, rows.size), row)
        focusKey = row.key
    }

    /** With "Checked items at the bottom", a new item goes above the checked items. */
    private fun firstCheckedIndex(): Int =
        if (settings.value?.checkedToBottom != true) rows.size
        else rows.indexOfLast { !it.checked } + 1

    /** Enter or pasted lines in one item make more items. */
    private fun splitRow(row: ItemRow) {
        val cursor = row.text.selection.start
        val text = row.text.text.toString()
        val lines = text.split('\n')
        val cursorLine = text.take(cursor).count { it == '\n' }
        row.text.replaceWith(lines.first())
        val at = rows.indexOf(row) + 1
        // Blank lines of pasted text are not items. A single Enter always makes one new item.
        val rest = lines.drop(1).let { l -> if (l.size > 1) l.filter { it.isNotBlank() } else l }
        val added = rest.map { newRow(ItemContent(if (rest.size > 1) it.trim() else it)) }
        rows.addAll(at, added)
        added.getOrNull(cursorLine - 1)?.let { it.text.edit { selection = TextRange(0) }; focusKey = it.key }
            ?: added.lastOrNull()?.let { focusKey = it.key }
    }

    fun removeRow(row: ItemRow) {
        val index = rows.indexOf(row).takeIf { it >= 0 } ?: return
        rows.removeAt(index)
        focusKey = rows.getOrNull(index - 1)?.key
    }

    /** Backspace at the start of an item joins it to the item above, if the user can see that item. */
    fun joinWithPrevious(row: ItemRow, hidden: Set<Long> = emptySet()): Boolean {
        val index = rows.indexOf(row)
        if (index <= 0 || rows[index - 1].key in hidden) return false
        val previous = rows[index - 1]
        val at = previous.text.text.length
        previous.text.edit { append(row.text.text.toString()); selection = TextRange(at) }
        rows.removeAt(index)
        focusKey = previous.key
        return true
    }

    fun move(from: Int, to: Int) {
        if (from == to || from !in rows.indices || to !in rows.indices) return
        rows.add(to, rows.removeAt(from))
    }

    fun setChecked(row: ItemRow, checked: Boolean) {
        row.checked = checked
        if (settings.value?.checkedToBottom != true) return
        rows.remove(row)
        rows.add(if (checked) rows.size else rows.indexOfLast { !it.checked } + 1, row)
    }

    /** Saves immediately, so that the alarm is correct also if Android stops the app now. */
    fun setReminder(row: ItemRow, reminder: ItemReminder?, onSaved: () -> Unit) {
        row.reminder = reminder
        appScope.launch(Dispatchers.Main.immediate) { flush(); onSaved() }
    }

    fun setAllChecked(checked: Boolean) = rows.forEach { it.checked = checked }
    fun invertChecked() = rows.forEach { it.checked = !it.checked }
    fun removeChecked() { rows.removeAll { it.checked } }

    fun sortRows(order: ItemOrder) {
        val sorted = when (order) {
            ItemOrder.PRIORITY -> rows.sortedByDescending { it.priority }
            ItemOrder.TEXT -> rows.sortedWith(compareBy(java.text.Collator.getInstance()) { it.text.text.toString() })
            ItemOrder.CHECKED_LAST -> rows.sortedBy { it.checked }
        }
        rows.clear()
        rows.addAll(sorted)
    }

    fun moveRowTo(row: ItemRow, otherNote: Long) {
        val item = row.content()
        rows.remove(row)
        appScope.launch {
            // First add the item to the other list. If the app stops here, the item is in both lists, not lost.
            if (!repository.appendItems(otherNote, listOf(item))) return@launch
            repository.save(noteId, content())
        }
    }

    private companion object {
        const val SAVE_DELAY_MS = 500L
        /** Keys of new rows start here, so that they are never equal to a database id. */
        const val NEW_KEYS = 1L shl 40
    }
}

enum class ItemOrder { PRIORITY, TEXT, CHECKED_LAST }

/** Changes only the part that is different, so that the cursor stays near the change. */
fun TextFieldState.replaceWith(new: String) {
    val old = text.toString()
    if (old == new) return
    val prefix = old.commonPrefixWith(new).length
    val suffix = old.substring(prefix).commonSuffixWith(new.substring(prefix)).length
    edit {
        replace(prefix, old.length - suffix, new.substring(prefix, new.length - suffix))
        selection = TextRange(new.length - suffix)
    }
}
