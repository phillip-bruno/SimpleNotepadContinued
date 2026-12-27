package com.wolfcola.simplenotepadcontinued

import android.app.Application
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import com.wolfcola.simplenotepadcontinued.data.SettingsRepository
import com.wolfcola.simplenotepadcontinued.data.db.NotesDatabase
import com.wolfcola.simplenotepadcontinued.system.Shortcuts
import com.wolfcola.simplenotepadcontinued.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import java.io.File

class NotepadApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.start()
    }
}

/** Manual dependency injection: one object of each type for the process. */
class AppContainer(val app: Application, database: NotesDatabase = NotesDatabase.open(app)) {
    val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = SettingsRepository(app, ioScope)
    val picturesDir = File(app.filesDir, "pictures").apply { mkdirs() }
    val repository = NotesRepository(database.notes(), picturesDir)
    val shortcuts = Shortcuts(app)
    val widgets = WidgetUpdater(app)

    /** Keeps the widgets and shortcuts equal to the database. Tests do not call this. */
    @OptIn(FlowPreview::class)
    fun start() {
        ioScope.launch {
            combine(repository.notes, repository.folders) { notes, folders -> notes to folders.map { it.folder } }
                .debounce(300).collect { (notes, folders) ->
                    widgets.updateAll()
                    shortcuts.sync(notes, folders)
                }
        }
    }
}
