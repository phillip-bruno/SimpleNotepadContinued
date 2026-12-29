package com.wolfcola.simplenotepadcontinued.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wolfcola.simplenotepadcontinued.R

@Composable
fun AppIcon(@DrawableRes icon: Int, description: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(painterResource(icon), description, modifier, tint)

@Composable
fun AppIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
) = IconButton(onClick, modifier, enabled) { AppIcon(icon, description, tint = if (enabled) tint else tint.copy(alpha = 0.38f)) }

/** The outline keeps menus, dialogs and sheets visible on a black background. */
@Composable
fun outline() = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

@Composable
fun AppMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    DropdownMenu(expanded, onDismiss, border = outline(), content = content)

@Composable
fun MenuItem(text: String, @DrawableRes icon: Int?, enabled: Boolean = true, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(text) },
    onClick = onClick,
    enabled = enabled,
    leadingIcon = icon?.let { { AppIcon(it, null) } },
)

@Composable
fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    confirm: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    dismiss: String? = stringResource(R.string.cancel),
    content: (@Composable () -> Unit)? = null,
) = AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.border(outline(), MaterialTheme.shapes.extraLarge),
    shape = MaterialTheme.shapes.extraLarge,
    title = { Text(title) },
    text = content,
    confirmButton = { TextButton(onConfirm, enabled = confirmEnabled) { Text(confirm) } },
    dismissButton = dismiss?.let { { TextButton(onDismiss) { Text(it) } } },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    title: String,
    onDismiss: () -> Unit,
    /** Stays visible below the content, also when the keyboard is open and the content scrolls. */
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    dragHandle = null,
    contentWindowInsets = { WindowInsets(0) },
) {
    // The outline is in the content, because a modifier of the sheet does not move with the sheet.
    Column(Modifier.fillMaxWidth().border(outline(), BottomSheetDefaults.ExpandedShape).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        BottomSheetDefaults.DragHandle()
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                .then(if (footer == null) Modifier.navigationBarsPadding().padding(bottom = 16.dp) else Modifier),
        ) {
            Text(
                title,
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            content()
        }
        if (footer != null) Box(Modifier.navigationBarsPadding().padding(top = 8.dp, bottom = 16.dp)) { footer() }
    }
}

/** Asks for one line of text, for example a folder name. */
@Composable
fun TextDialog(
    title: String,
    initial: String,
    confirm: String,
    onDismiss: () -> Unit,
    label: String? = null,
    singleLine: Boolean = true,
    onConfirm: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AppDialog(title, onDismiss, confirm, { onConfirm(text.trim()) }, confirmEnabled = text.isNotBlank()) {
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus),
            label = label?.let { { Text(it) } }, singleLine = singleLine, maxLines = 6,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPicker(selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) = FlowRow(modifier) {
    NotePalette.indices.forEach { index ->
        val name = stringResource(NotePalette[index].label)
        Box(
            Modifier.size(56.dp)
                .selectable(selected == index, role = Role.RadioButton) { onSelect(index) }
                .semantics { contentDescription = name },
            Alignment.Center,
        ) {
            Surface(
                Modifier.size(40.dp), CircleShape,
                color = noteColor(index, MaterialTheme.colorScheme.surface),
                border = BorderStroke(if (selected == index) 3.dp else 1.dp, MaterialTheme.colorScheme.run { if (selected == index) primary else outline }),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val mark = when {
                        selected == index -> R.drawable.ic_check
                        index == 0 -> R.drawable.ic_close
                        else -> null
                    }
                    // The palette is light at night and dark in the day. Thus the surface color gives good contrast.
                    mark?.let { AppIcon(it, null, Modifier.size(20.dp), if (index == 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface) }
                }
            }
        }
    }
}

/** A list row on the background of its parent. Put the click action in [modifier]. */
@Composable
fun AppListItem(
    headline: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supporting: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) = ListItem(
    modifier = modifier,
    leadingContent = leading,
    trailingContent = trailing,
    supportingContent = supporting,
    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    content = headline,
)

/** Shown when a list has no notes. */
@Composable
fun EmptyState(@DrawableRes icon: Int, text: String, modifier: Modifier = Modifier) = Column(
    modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    AppIcon(icon, null, Modifier.size(48.dp), MaterialTheme.colorScheme.primary)
    Text(text, Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}
