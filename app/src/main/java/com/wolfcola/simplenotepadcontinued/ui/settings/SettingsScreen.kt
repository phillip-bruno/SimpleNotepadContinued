package com.wolfcola.simplenotepadcontinued.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.NoteFont
import com.wolfcola.simplenotepadcontinued.data.ThemeMode
import com.wolfcola.simplenotepadcontinued.ui.common.AppIconButton
import com.wolfcola.simplenotepadcontinued.ui.common.AppListItem
import com.wolfcola.simplenotepadcontinued.ui.common.AppSheet
import com.wolfcola.simplenotepadcontinued.ui.editor.noteTextStyle
import com.wolfcola.simplenotepadcontinued.ui.theme.AccentChoices
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(s: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, actions: SettingsActions, onBack: () -> Unit) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.settings)) },
            navigationIcon = { AppIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), onBack) },
        )
    },
) { padding ->
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
        Section(R.string.appearance)
        Choice(
            stringResource(R.string.theme),
            listOf(ThemeMode.SYSTEM to R.string.theme_system, ThemeMode.DAY to R.string.theme_day, ThemeMode.NIGHT to R.string.theme_night)
                .map { it.first to stringResource(it.second) }, s.themeMode,
        ) { mode -> update { it.copy(theme = mode.name) } }
        if (s.themeMode != ThemeMode.DAY) Toggle(R.string.pure_black, R.string.pure_black_info, s.pureBlack) { v -> update { it.copy(pureBlack = v) } }
        Toggle(R.string.dynamic_color, R.string.dynamic_color_info, s.dynamicColor) { v -> update { it.copy(dynamicColor = v) } }
        if (!s.dynamicColor) Choice(
            stringResource(R.string.accent), AccentChoices.map { it.second to it.first }, s.accentArgb,
        ) { v -> update { it.copy(accentArgb = v) } }
        Choice(
            stringResource(R.string.font),
            listOf(NoteFont.DEFAULT to R.string.font_default, NoteFont.SERIF to R.string.font_serif, NoteFont.MONO to R.string.font_mono)
                .map { it.first to stringResource(it.second) } + listOfNotNull(s.customFontName?.let { NoteFont.CUSTOM to it }), s.noteFont,
        ) { font -> update { it.copy(font = font.name) } }
        val fontFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(actions.importFont) }
        Link(R.string.import_font, stringResource(R.string.import_font_info)) { actions.beforePicker(); fontFile.launch(arrayOf("font/*", "application/x-font-ttf", "application/octet-stream")) }
        TextSize(s, update)
        Toggle(R.string.ruled_lines, null, s.ruledLines) { v -> update { it.copy(ruledLines = v) } }
        val background = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(actions.setBackground) }
        Link(R.string.background_picture, stringResource(if (s.backgroundFile == null) R.string.background_none else R.string.background_remove)) {
            if (s.backgroundFile != null) actions.setBackground(null)
            else { actions.beforePicker(); background.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }

        Section(R.string.note_list)
        Choice(stringResource(R.string.preview_lines), (0..4).map { it to if (it == 0) stringResource(R.string.off) else "$it" }, s.previewLines) { v -> update { it.copy(previewLines = v) } }
        Toggle(R.string.use_folders, null, s.foldersEnabled) { v -> update { it.copy(foldersEnabled = v) } }
        if (s.foldersEnabled) Toggle(R.string.folders_on_start, null, s.openFoldersOnStart) { v -> update { it.copy(openFoldersOnStart = v) } }
        Toggle(R.string.swipe, R.string.swipe_info, s.swipeActions) { v -> update { it.copy(swipeActions = v) } }

        Section(R.string.editor)
        Toggle(R.string.restore_cursor, R.string.restore_cursor_info, s.restoreCursor) { v -> update { it.copy(restoreCursor = v) } }
        Toggle(R.string.show_counts, null, s.showCounts) { v -> update { it.copy(showCounts = v) } }
        Toggle(R.string.checked_to_bottom, null, s.checkedToBottom) { v -> update { it.copy(checkedToBottom = v) } }
        Toggle(R.string.new_item_button, null, s.newItemButton) { v -> update { it.copy(newItemButton = v) } }

        Section(R.string.privacy)
        Toggle(R.string.app_lock, R.string.app_lock_info, s.appLock) { actions.setAppLock(it) }
        Toggle(R.string.hide_in_recents, null, s.hideInRecents) { v -> update { it.copy(hideInRecents = v) } }

        Section(R.string.backup)
        Link(R.string.data, stringResource(R.string.data_info), actions.openData)

        Section(R.string.about)
        Text(
            stringResource(R.string.about_info, actions.version), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** What the settings screen can do outside of the settings file. */
class SettingsActions(
    val version: String = "1.0.0",
    val importFont: (Uri) -> Unit = {},
    val setBackground: (Uri?) -> Unit = {},
    val setAppLock: (Boolean) -> Unit = {},
    val beforePicker: () -> Unit = {},
    val openData: () -> Unit = {},
)

@Composable
fun Link(title: Int, info: String?, onClick: () -> Unit) = AppListItem(
    headline = { Text(stringResource(title)) },
    modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    supporting = info?.let { { Text(it) } },
)

@Composable
fun Section(title: Int) = Text(
    stringResource(title), Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp).semantics { heading() },
    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
)

@Composable
fun Toggle(title: Int, info: Int?, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = AppListItem(
    headline = { Text(stringResource(title)) },
    modifier = Modifier.toggleable(value, enabled, Role.Switch, onValueChange = onChange),
    supporting = info?.let { { Text(stringResource(it)) } },
    trailing = { Switch(value, null, enabled = enabled) },
)

@Composable
fun <T> Choice(title: String, options: List<Pair<T, String>>, value: T, onSelect: (T) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    AppListItem(
        headline = { Text(title) },
        modifier = Modifier.clickable(role = Role.Button) { open = true },
        supporting = { Text(options.firstOrNull { it.first == value }?.second.orEmpty()) },
    )
    if (open) AppSheet(title, { open = false }) {
        options.forEach { (option, label) ->
            Row(
                Modifier.fillMaxWidth().selectable(option == value, role = Role.RadioButton) { onSelect(option); open = false }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(option == value, null)
                Text(label, Modifier.padding(start = 16.dp))
            }
        }
    }
}

@Composable
private fun TextSize(s: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit) {
    var scale by remember(s.textScale) { mutableFloatStateOf(s.textScale) }
    val slider = remember { SliderState(s.textScale, steps = 11, trackRange = 0.8f..2f) }
    slider.value = scale
    val label = stringResource(R.string.text_size)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("$label: ${(scale * 100).roundToInt()}%")
        Slider(
            slider, modifier = Modifier.semantics { contentDescription = label },
            onValueChange = { scale = (it * 10).roundToInt() / 10f }, onValueChangeFinished = { update { it.copy(textScale = scale) } },
        )
        Text(stringResource(R.string.text_size_example), style = noteTextStyle(s.copy(textScale = scale)))
    }
}
