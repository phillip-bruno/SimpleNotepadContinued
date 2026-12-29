package com.wolfcola.simplenotepadcontinued.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.ItemReminder
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.reminder.first
import com.wolfcola.simplenotepadcontinued.reminder.next
import com.wolfcola.simplenotepadcontinued.text.SearchText
import com.wolfcola.simplenotepadcontinued.ui.common.AppIcon
import com.wolfcola.simplenotepadcontinued.ui.common.AppIconButton
import com.wolfcola.simplenotepadcontinued.ui.common.AppMenu
import com.wolfcola.simplenotepadcontinued.ui.common.MenuItem
import com.wolfcola.simplenotepadcontinued.ui.common.PriorityPalette
import com.wolfcola.simplenotepadcontinued.ui.common.dragHandle
import com.wolfcola.simplenotepadcontinued.ui.common.formatWhen
import com.wolfcola.simplenotepadcontinued.ui.common.priorityColor
import com.wolfcola.simplenotepadcontinued.ui.common.rememberReorderState
import java.time.ZoneId

@Composable
fun ChecklistEditor(
    vm: EditorViewModel,
    editable: Boolean,
    filter: String,
    showAdd: Boolean,
    textStyle: TextStyle,
    highlight: OutputTransformation?,
    terms: List<String>,
    mark: SpanStyle,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onMoveToOther: (ItemRow) -> Unit,
    onReminder: (ItemRow) -> Unit,
    header: @Composable () -> Unit,
) {
    val list = rememberLazyListState()
    val words = SearchText.words(filter)
    // Calculated only when the filter changes. Thus a row does not go away while the user changes it, and new rows show.
    val hidden = remember(vm, filter) {
        vm.rows.filterNot { row -> SearchText.normalize(row.text.text.toString()).let { t -> words.all { it in t } } }.mapTo(HashSet()) { it.key }
    }
    val visible = if (hidden.isEmpty()) vm.rows else vm.rows.filter { it.key !in hidden }
    // A row that is not on the screen cannot get the focus. Scroll to it first.
    LaunchedEffect(vm.focusKey) {
        val key = vm.focusKey ?: return@LaunchedEffect
        // A row on the screen gets the focus in this time, and then this work stops.
        repeat(2) { withFrameNanos {} }
        val index = visible.indexOfFirst { it.key == key }
        if (index < 0) vm.focusKey = null
        else list.animateScrollToItem(index + 1, -(list.layoutInfo.viewportSize.height / 3))
    }
    val reorder = rememberReorderState(list, canMove = { it is Long }) { from, to ->
        vm.move(vm.rows.indexOfFirst { it.key == from }, vm.rows.indexOfFirst { it.key == to })
    }
    LazyColumn(modifier.fillMaxSize(), list, contentPadding) {
        item(key = "header") { header() }
        items(visible, key = { it.key }) { row ->
            val dragged = reorder.draggedKey == row.key
            ItemEditor(
                vm, row, editable, textStyle, highlight, terms, mark, onMoveToOther, onReminder, hidden,
                // A filtered list does not show all the rows. Thus the drag result would not be clear.
                handle = if (editable && words.isEmpty()) Modifier.dragHandle(reorder, row.key) else null,
                modifier = if (dragged) Modifier.zIndex(1f).graphicsLayer { translationY = reorder.offsetOf(row.key) }
                    .background(MaterialTheme.colorScheme.secondaryContainer) else Modifier.animateItem(),
            )
        }
        if (editable && (showAdd || vm.rows.isEmpty()) && words.isEmpty()) item(key = "add") {
            TextButton({ vm.addRow() }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
                AppIcon(R.drawable.ic_add, null)
                Text(stringResource(R.string.new_item), Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun ItemEditor(
    vm: EditorViewModel,
    row: ItemRow,
    editable: Boolean,
    textStyle: TextStyle,
    highlight: OutputTransformation?,
    terms: List<String>,
    mark: SpanStyle,
    onMoveToOther: (ItemRow) -> Unit,
    onReminder: (ItemRow) -> Unit,
    hidden: Set<Long>,
    handle: Modifier?,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(vm.focusKey) { if (vm.focusKey == row.key) { focus.requestFocus(); vm.focusKey = null } }

    val index = vm.rows.indexOf(row)
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    val itemLabel = stringResource(R.string.item_number, index + 1)
    val priorityLabel = stringResource(PriorityPalette[row.priority.coerceIn(0, 3)].label)
    val text = row.text.text.toString()

    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).fillMaxHeight().padding(vertical = 2.dp).background(priorityColor(row.priority)))
        if (handle != null) Box(
            handle.size(width = 32.dp, height = 48.dp).semantics {
                contentDescription = itemLabel
                customActions = listOf(
                    CustomAccessibilityAction(up) { vm.move(index, index - 1); true },
                    CustomAccessibilityAction(down) { vm.move(index, index + 1); true },
                )
            },
            Alignment.Center,
        ) { AppIcon(R.drawable.ic_drag_indicator, null, tint = colors.outline) }
        Checkbox(
            row.checked, { vm.setChecked(row, it) }, enabled = editable,
            modifier = Modifier.semantics { contentDescription = text.ifBlank { itemLabel } + if (row.priority > 0) ", $priorityLabel" else "" },
        )
        val rowStyle = textStyle.copy(
            color = if (row.checked) colors.onSurfaceVariant else colors.onSurface,
            textDecoration = if (row.checked || row.struck) TextDecoration.LineThrough else null,
        )
        Column(Modifier.weight(1f)) {
            if (!editable) ReadOnlyText(text, rowStyle, terms, mark, Modifier.padding(vertical = 10.dp))
            else BasicTextField(
                row.text,
                Modifier.fillMaxWidth().padding(vertical = 10.dp).focusRequester(focus).onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = itemLabel }
                    .onPreviewKeyEvent { e ->
                        if (e.key == Key.Backspace && e.type == KeyEventType.KeyDown && row.text.selection.end == 0) {
                            vm.joinWithPrevious(row, hidden)
                        } else false
                    },
                inputTransformation = remember(vm) { vm.limit(NotesRepository.MAX_CHARS) },
                textStyle = rowStyle,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                cursorBrush = SolidColor(colors.primary),
                outputTransformation = highlight,
            )
            row.reminder?.let { ReminderLine(it, row.checked, if (editable) ({ onReminder(row) }) else null) }
        }
        if (editable) Box {
            AppIconButton(R.drawable.ic_more_vert, stringResource(R.string.more_for, text.ifBlank { itemLabel }), { menu = true }, tint = if (focused) colors.onSurface else colors.outline)
            AppMenu(menu, { menu = false }) {
                PriorityPalette.forEachIndexed { p, color ->
                    MenuItem(stringResource(color.label), if (row.priority == p) R.drawable.ic_check else R.drawable.ic_flag) { menu = false; row.priority = p }
                }
                HorizontalDivider()
                MenuItem(stringResource(R.string.reminder), if (row.reminder == null) R.drawable.ic_alarm_add else R.drawable.ic_alarm) { menu = false; onReminder(row) }
                MenuItem(stringResource(R.string.insert_below), R.drawable.ic_add) { menu = false; vm.addRow(row) }
                MenuItem(stringResource(R.string.strikethrough), if (row.struck) R.drawable.ic_check else R.drawable.ic_strikethrough_s) { menu = false; row.struck = !row.struck }
                MenuItem(stringResource(R.string.move_to_top), R.drawable.ic_keyboard_arrow_up) { menu = false; vm.move(index, 0) }
                MenuItem(stringResource(R.string.move_to_bottom), R.drawable.ic_keyboard_arrow_down) { menu = false; vm.move(index, vm.rows.lastIndex) }
                MenuItem(stringResource(R.string.move_to_checklist), R.drawable.ic_drive_file_move) { menu = false; onMoveToOther(row) }
                MenuItem(stringResource(R.string.delete), R.drawable.ic_delete) { menu = false; vm.removeRow(row) }
            }
        }
    }
}

/** The time and the repeat of a reminder, below the text of the item. */
@Composable
private fun ReminderLine(reminder: ItemReminder, checked: Boolean, onClick: (() -> Unit)?) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val repeats = reminder.repeat != Repeat.NONE
    val next = reminder.next()
    val time = next ?: reminder.first()?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: return
    val color = when {
        // A ticked item does not ring again, unless its reminder repeats.
        checked && !repeats -> colors.onSurfaceVariant
        next != null -> colors.primary
        else -> colors.error
    }
    Row(
        Modifier.then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).fillMaxWidth().heightIn(min = 32.dp).padding(bottom = 8.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        AppIcon(
            if (repeats) R.drawable.ic_schedule else R.drawable.ic_alarm, stringResource(if (next != null) R.string.reminder else R.string.reminder_done),
            Modifier.size(14.dp), color,
        )
        Text(
            formatWhen(context, time) + if (repeats) " · " + repeatText(reminder.repeat, reminder.days) else "",
            color = color, style = MaterialTheme.typography.labelMedium,
        )
    }
}
