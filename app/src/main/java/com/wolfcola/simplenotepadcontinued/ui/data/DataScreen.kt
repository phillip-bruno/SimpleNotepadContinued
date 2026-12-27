package com.wolfcola.simplenotepadcontinued.ui.data

import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.system.NoteLock
import com.wolfcola.simplenotepadcontinued.transfer.TextImport
import com.wolfcola.simplenotepadcontinued.ui.common.AppDialog
import com.wolfcola.simplenotepadcontinued.ui.common.AppIcon
import com.wolfcola.simplenotepadcontinued.ui.common.AppIconButton
import com.wolfcola.simplenotepadcontinued.ui.common.AppListItem
import com.wolfcola.simplenotepadcontinued.ui.common.formatWhen
import com.wolfcola.simplenotepadcontinued.ui.settings.Choice
import com.wolfcola.simplenotepadcontinued.ui.settings.Section
import com.wolfcola.simplenotepadcontinued.ui.settings.Toggle
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The name that the user sees, for example "Documents/Notes". */
private fun folderName(uri: String): String = Uri.decode(uri).substringAfterLast(':').ifEmpty { Uri.decode(uri).substringAfterLast('/') }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataScreen(vm: DataViewModel, s: AppSettings, lock: NoteLock, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var includeLocked by rememberSaveable { mutableStateOf(false) }

    /** Asks for the phone lock if the file will contain locked notes. */
    fun guarded(locked: Boolean, action: () -> Unit) {
        scope.launch {
            if (locked && activity != null && vm.hasLockedNotes()) lock.ask(activity, lock.title(note = true)) { lock.expectReturn(); action() }
            else { lock.expectReturn(); action() }
        }
    }

    val tree = ActivityResultContracts.OpenDocumentTree()
    val backupFolder = rememberLauncherForActivityResult(tree) { it?.let(vm::setBackupFolder) }
    val backupFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(vm::backupToFile) }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::openBackup) }
    val textFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) vm.readFiles(it) }
    val textFolder = rememberLauncherForActivityResult(tree) { it?.let(vm::readFolder) }
    val export = rememberLauncherForActivityResult(tree) { it?.let { uri -> vm.export(uri, includeLocked) } }
    val autoExport = rememberLauncherForActivityResult(tree) { it?.let(vm::setExportFolder) }

    Scaffold(topBar = {
        TopAppBar({ Text(stringResource(R.string.data)) }, navigationIcon = { AppIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), onBack) })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = padding.calculateBottomPadding())) {
                @Composable
                fun row(title: Int, info: String?, icon: Int, onClick: () -> Unit) = AppListItem(
                    headline = { Text(stringResource(title)) },
                    modifier = Modifier.clickable(!vm.busy, role = Role.Button, onClick = onClick),
                    supporting = info?.let { { Text(it) } },
                    leading = { AppIcon(icon, null) },
                )

                Section(R.string.backup)
                val folder = s.backupFolder
                if (folder == null) row(R.string.daily_backup, stringResource(R.string.daily_backup_info), R.drawable.ic_backup) { guarded(true) { backupFolder.launch(null) } }
                else {
                    row(R.string.daily_backup, folderName(folder), R.drawable.ic_folder) { guarded(true) { backupFolder.launch(null) } }
                    row(
                        R.string.back_up_now,
                        s.lastBackupAt?.let { stringResource(R.string.last_backup, formatWhen(context, it)) } ?: stringResource(R.string.no_backup_yet), R.drawable.ic_backup, vm::backupNow,
                    )
                    s.lastBackupError?.let { error ->
                        AppListItem(
                            headline = { Text(stringResource(R.string.backup_failed), color = MaterialTheme.colorScheme.error) },
                            supporting = { Text(stringResource(R.string.backup_failed_info, error)) },
                            leading = { AppIcon(R.drawable.ic_warning, null, tint = MaterialTheme.colorScheme.error) },
                        )
                    }
                    row(R.string.stop_daily_backup, null, R.drawable.ic_close) { vm.setBackupFolder(null) }
                }
                row(R.string.backup_to_file, stringResource(R.string.backup_to_file_info), R.drawable.ic_download) { guarded(true) { backupFile.launch("simple-notepad-${LocalDate.now()}.zip") } }
                row(R.string.restore_backup, stringResource(R.string.restore_backup_info), R.drawable.ic_restore) { guarded(false) { openBackup.launch(arrayOf("application/zip", "application/octet-stream")) } }
                Info(R.string.backup_locked_info)

                Section(R.string.import_text)
                row(R.string.import_files, null, R.drawable.ic_upload_file) { guarded(false) { textFiles.launch(arrayOf("text/*", "application/octet-stream")) } }
                row(R.string.import_folder, null, R.drawable.ic_folder_open) { guarded(false) { textFolder.launch(null) } }
                Info(R.string.import_info)

                Section(R.string.export_text)
                Toggle(R.string.include_locked, null, includeLocked) { includeLocked = it }
                row(R.string.export_all, stringResource(R.string.export_info), R.drawable.ic_download) { guarded(includeLocked) { export.launch(null) } }
                val auto = s.exportFolder
                row(R.string.daily_export, auto?.let(::folderName) ?: stringResource(R.string.daily_export_info), R.drawable.ic_schedule) { guarded(false) { autoExport.launch(null) } }
                if (auto != null) row(R.string.stop_daily_export, null, R.drawable.ic_close) { vm.setExportFolder(null) }
            }
        }
    }
    vm.restore?.let { RestoreDialog(vm, it.second.notes.size, it.second.createdAt) }
    vm.import?.let { ImportDialog(vm) }
    vm.result?.let { ResultDialog(it) { vm.result = null } }
}

@Composable
private fun Info(text: Int) = Text(
    stringResource(text), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
)

@Composable
private fun RestoreDialog(vm: DataViewModel, count: Int, createdAt: Long) {
    val context = LocalContext.current
    var replace by remember { mutableStateOf(false) }
    val close = { vm.restore = null }
    if (replace) AppDialog(stringResource(R.string.replace_all_question), close, stringResource(R.string.replace_all_notes), { vm.restore(replace = true) }) {
        Text(stringResource(R.string.replace_all_info))
    } else AppDialog(stringResource(R.string.restore_backup), close, stringResource(R.string.add_missing_notes), { vm.restore(replace = false) }) {
        Column {
            Text(pluralStringResource(R.plurals.backup_contains, count, count, DateFormat.getMediumDateFormat(context).format(createdAt)))
            Text(stringResource(R.string.add_missing_info), Modifier.padding(top = 8.dp))
            TextButton({ replace = true }, Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.replace_all_notes)) }
        }
    }
}

/** Shows how many files there are. For files that are not Unicode, the user selects the encoding and sees the text. */
@Composable
private fun ImportDialog(vm: DataViewModel) {
    val files = vm.import.orEmpty()
    val unknown = files.filter { !it.isUnicode }
    AppDialog(pluralStringResource(R.plurals.import_question, files.size, files.size), { vm.import = null }, stringResource(R.string.import_action), vm::importFiles) {
        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
            if (unknown.isNotEmpty()) {
                Text(pluralStringResource(R.plurals.unknown_encoding, unknown.size, unknown.size))
                Choice(stringResource(R.string.encoding), TextImport.CHARSETS.map { it to it }, vm.charset) { vm.charset = it }
            }
            val example = unknown.firstOrNull() ?: files.firstOrNull() ?: return@Column
            val content = remember(example, vm.charset) { TextImport.toContent(example.name, TextImport.decode(example.bytes, vm.charset)) }
            Text(stringResource(R.string.example), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            Text(content.toPlainText(withTitle = true).take(300))
        }
    }
}

@Composable
private fun ResultDialog(result: DataResult, onClose: () -> Unit) {
    val text = when (result) {
        DataResult.BackupDone -> stringResource(R.string.backup_done)
        is DataResult.Restored -> pluralStringResource(R.plurals.notes_added, result.count, result.count)
        is DataResult.Imported -> listOfNotNull(
            pluralStringResource(R.plurals.notes_added, result.result.added, result.result.added),
            result.result.duplicates.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.duplicates_skipped, it, it) },
            result.result.empty.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.empty_skipped, it, it) },
            result.result.tooLarge.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.files_too_large, it.take(20).joinToString("\n")) },
        ).joinToString("\n")
        is DataResult.Exported -> pluralStringResource(R.plurals.notes_exported, result.count, result.count)
        DataResult.NoFiles -> stringResource(R.string.no_files)
        DataResult.NewerBackup -> stringResource(R.string.newer_backup)
        is DataResult.Failed -> stringResource(R.string.data_failed, result.message)
    }
    AppDialog(stringResource(R.string.data), onClose, stringResource(R.string.close), onClose, dismiss = null) { Text(text) }
}
