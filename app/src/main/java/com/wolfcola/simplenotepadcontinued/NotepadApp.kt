package com.wolfcola.simplenotepadcontinued

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import com.wolfcola.simplenotepadcontinued.data.PictureStore
import com.wolfcola.simplenotepadcontinued.data.SettingsRepository
import com.wolfcola.simplenotepadcontinued.data.db.NotesDatabase
import com.wolfcola.simplenotepadcontinued.reminder.Reminders
import com.wolfcola.simplenotepadcontinued.system.DailyWorker
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest
import com.wolfcola.simplenotepadcontinued.system.NoteFiles
import com.wolfcola.simplenotepadcontinued.system.NoteLock
import com.wolfcola.simplenotepadcontinued.system.Shortcuts
import com.wolfcola.simplenotepadcontinued.transfer.DataTransfer
import com.wolfcola.simplenotepadcontinued.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime

/** It is open only for the test that starts the real app. */
open class NotepadApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(container.lock)
        container.start()
        DailyWorker.schedule(this)
    }
}

/** Manual dependency injection: one object of each type for the process. */
class AppContainer(
    val app: Application,
    database: NotesDatabase = NotesDatabase.open(app),
    /** The time for the reminder window. Tests use a fixed time. */
    val clock: () -> LocalDateTime = LocalDateTime::now,
) {
    val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = SettingsRepository(app, ioScope)
    val picturesDir = File(app.filesDir, "pictures").apply { mkdirs() }
    val repository = NotesRepository(database.notes(), picturesDir)
    val pictures = PictureStore(app, picturesDir, database.notes())
    val files = NoteFiles(app, settings, pictures)
    val transfer = DataTransfer(app, repository, settings, picturesDir)
    val reminders = Reminders(app, database.notes(), settings)
    val lock = NoteLock(app)
    val shortcuts = Shortcuts(app)
    val widgets = WidgetUpdater(app)

    /**
     * What a widget, shortcut or notification wants to open. The app clears it after use. It is here,
     * so that it stays after a rotation while the app lock is closed.
     */
    val request = MutableStateFlow<LaunchRequest?>(null)

    /** Text or pictures from a different app. It is here, so that a rotation does not lose it. */
    val incoming = MutableStateFlow<LaunchRequest.Share?>(null)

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
        ioScope.launch {
            combine(repository.notes, settings.settings.filterNotNull().map { it.stickyNotes }.distinctUntilChanged(), reminders.refreshes) { n, s, _ -> n to s }
                .debounce(300).collect { (notes, sticky) ->
                    reminders.syncSticky(notes, sticky)
                    reminders.syncReminders(notes)
                }
        }
        ioScope.launch { repository.dao.observeItemAlarms().distinctUntilChanged().debounce(300).collect { reminders.syncItems() } }
        // "Force stop" deletes the alarms, and Android sends no message about it.
        ioScope.launch { reminders.rescheduleAll() }
    }
}
