package com.wolfcola.simplenotepadcontinued.ui.list

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NoteListRow
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.text.SearchText
import com.wolfcola.simplenotepadcontinued.ui.common.AppIcon
import com.wolfcola.simplenotepadcontinued.ui.common.formatWhen
import com.wolfcola.simplenotepadcontinued.ui.common.noteColor
import com.wolfcola.simplenotepadcontinued.ui.theme.LocalNight

@Composable
fun noteTitle(row: NoteListRow): String = row.title.ifBlank {
    if (row.locked) stringResource(R.string.locked_note)
    else row.preview.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: stringResource(R.string.untitled)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun NoteRow(
    row: NoteListRow,
    words: List<String>,
    previewLines: Int,
    showFolder: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth()
            .background(if (selected) colors.secondaryContainer else colors.background)
            .combinedClickable(onLongClickLabel = stringResource(R.string.select), onLongClick = onLongClick, onClick = onClick)
            .semantics { this.selected = selected }
            .height(IntrinsicSize.Min).heightIn(min = 64.dp),
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(noteColor(row.color, Color.Transparent)))
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (row.pinned) AppIcon(R.drawable.ic_push_pin_fill, stringResource(R.string.pinned), Modifier.size(16.dp), colors.primary)
                if (row.locked) AppIcon(R.drawable.ic_lock, stringResource(R.string.locked), Modifier.size(16.dp), colors.primary)
                Text(
                    highlight(noteTitle(row), words), Modifier.weight(1f),
                    color = noteColor(row.color, colors.onSurface), fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (row.kind == NoteKind.CHECKLIST && !row.locked) ProgressBadge(row.checkedCount, row.itemCount)
            }
            // If the note has no title, the first line is already above.
            val preview = remember(row.preview, row.title, previewLines) {
                val lines = row.preview.lineSequence().filter { it.isNotBlank() }
                (if (row.title.isBlank()) lines.drop(1) else lines).take(previewLines).joinToString("\n")
            }
            if (previewLines > 0 && preview.isNotEmpty()) Text(
                highlight(preview, words), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, maxLines = previewLines, overflow = TextOverflow.Ellipsis,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val context = LocalContext.current
                Meta(formatWhen(context, row.updatedAt))
                if (showFolder && row.folderName != null) Meta(row.folderName, R.drawable.ic_folder)
                if (row.pictureCount > 0) Meta(row.pictureCount.toString(), R.drawable.ic_image, stringResource(R.string.pictures))
                // The next alarm of the note or of one of its items.
                val at = listOfNotNull(row.reminderAt, row.itemReminderAt).minOrNull()
                val time = at ?: row.reminderFiredAt
                if (time != null) Meta(
                    formatWhen(context, time),
                    if (at == row.reminderAt && row.reminderRepeat != null && row.reminderRepeat != Repeat.NONE) R.drawable.ic_schedule else R.drawable.ic_alarm,
                    stringResource(if (at != null) R.string.reminder else R.string.reminder_done),
                    if (at != null) colors.primary else colors.error,
                )
            }
        }
    }
}

@Composable
private fun Meta(text: String, icon: Int? = null, label: String? = null, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        icon?.let { AppIcon(it, label, Modifier.size(14.dp), color) }
        Text(text, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

/** 12/20. Orange at the start, yellow after one third, green when all items are checked. */
@Composable
private fun ProgressBadge(done: Int, total: Int) {
    if (total == 0) return
    val color = noteColor(if (done == total) 4 else if (done * 3 >= total) 3 else 2, Color.Gray)
    val label = stringResource(R.string.progress, done, total)
    Text(
        "$done/$total",
        Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics { contentDescription = label },
        color = if (LocalNight.current) Color.Black else Color.White, fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.labelMedium,
    )
}

/** Marks the search words. */
@Composable
fun highlight(text: String, words: List<String>): AnnotatedString {
    val style = SpanStyle(background = MaterialTheme.colorScheme.primary, color = MaterialTheme.colorScheme.onPrimary)
    return remember(text, words, style) {
        if (words.isEmpty()) AnnotatedString(text) else buildAnnotatedString {
            append(text)
            SearchText.findAll(text, words).forEach { addStyle(style, it.first, it.last + 1) }
        }
    }
}
