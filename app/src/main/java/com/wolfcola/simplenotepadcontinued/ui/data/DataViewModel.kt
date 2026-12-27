package com.wolfcola.simplenotepadcontinued.ui.data

import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wolfcola.simplenotepadcontinued.AppContainer
import com.wolfcola.simplenotepadcontinued.transfer.BackupData
import com.wolfcola.simplenotepadcontinued.transfer.ImportFile
import com.wolfcola.simplenotepadcontinued.transfer.ImportResult
import com.wolfcola.simplenotepadcontinued.transfer.NewerBackupException
import com.wolfcola.simplenotepadcontinued.transfer.TextImport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

sealed interface DataResult {
    data object BackupDone : DataResult
    data class Restored(val count: Int) : DataResult
    data class Imported(val result: ImportResult) : DataResult
    data class Exported(val count: Int) : DataResult
    data object NoFiles : DataResult
    data object NewerBackup : DataResult
    data class Failed(val message: String) : DataResult
}

/** Long work on the data. It continues after a rotation, and also after the user closes the screen. */
class DataViewModel(private val app: AppContainer) : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var result by mutableStateOf<DataResult?>(null)

    /** A backup that waits for the confirmation of the user. */
    var restore by mutableStateOf<Pair<Uri, BackupData>?>(null)

    /** Files that wait for the confirmation of the user. */
    var import by mutableStateOf<List<ImportFile>?>(null)
    var charset by mutableStateOf(TextImport.CHARSETS.first())

    private fun run(action: suspend () -> DataResult?) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            result = try {
                app.ioScope.async { runCatching { action() } }.await().getOrThrow()
            } catch (e: CancellationException) {
                throw e
            } catch (_: NewerBackupException) {
                DataResult.NewerBackup
            } catch (e: Exception) {
                Log.w("DataViewModel", "failed", e)
                DataResult.Failed(e.message ?: e.javaClass.simpleName)
            } finally {
                busy = false
            }
        }
    }

    fun setBackupFolder(uri: Uri?) = run {
        if (uri == null) { app.settings.updateNow { it.copy(backupFolder = null, lastBackupError = null) }; return@run null }
        app.transfer.keepAccess(uri)
        app.settings.updateNow { it.copy(backupFolder = uri.toString(), lastBackupNoteCount = 0, lastGoodBackup = null) }
        backupToFolder()
    }

    fun backupNow() = run { backupToFolder() }

    private suspend fun backupToFolder(): DataResult =
        if (app.transfer.backupToFolder(onlyIfChanged = false)) DataResult.BackupDone
        else DataResult.Failed(app.settings.settings.value?.lastBackupError.orEmpty())

    fun backupToFile(uri: Uri) = run { app.transfer.backupToFile(uri); DataResult.BackupDone }

    fun openBackup(uri: Uri) = run { restore = uri to app.transfer.open(uri); null }

    fun restore(replace: Boolean) {
        val (uri, _) = restore ?: return
        restore = null
        run {
            val count = app.transfer.restore(uri, replace)
            app.reminders.rescheduleAll()
            DataResult.Restored(count)
        }
    }

    fun readFiles(uris: List<Uri>) = run { app.transfer.readFiles(uris).offer() }
    fun readFolder(uri: Uri) = run { app.transfer.readFolder(uri).offer() }
    private fun List<ImportFile>.offer(): DataResult? = if (isEmpty()) DataResult.NoFiles else { import = this; null }

    fun importFiles() {
        val files = import ?: return
        import = null
        run { DataResult.Imported(app.transfer.import(files, charset, null)) }
    }

    fun export(uri: Uri, includeLocked: Boolean) = run { DataResult.Exported(app.transfer.export(uri, includeLocked)) }

    fun setExportFolder(uri: Uri?) = run {
        uri?.let(app.transfer::keepAccess)
        app.settings.updateNow { it.copy(exportFolder = uri?.toString()) }
        app.repository.dao.clearExportKeys()
        app.transfer.autoExport()
        null
    }

    /** Locked notes go to a file that all apps with access to the folder can read. Thus the phone lock comes first. */
    suspend fun hasLockedNotes(): Boolean = app.transfer.lockedCount() > 0
}
