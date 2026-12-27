package com.wolfcola.simplenotepadcontinued

import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest
import com.wolfcola.simplenotepadcontinued.ui.clickIcon
import com.wolfcola.simplenotepadcontinued.ui.field
import com.wolfcola.simplenotepadcontinued.ui.waitFor
import com.wolfcola.simplenotepadcontinued.ui.waitForText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Starts the real application class, with the database file, the alarms and the daily work. */
@RunWith(RobolectricTestRunner::class)
@Config(application = RealAppTest.App::class, qualifiers = "w360dp-h800dp-xhdpi")
class RealAppTest {
    /** On a phone, a content provider starts WorkManager before the app. Robolectric starts the app first. */
    class App : NotepadApp() {
        override fun onCreate() { WorkManagerTestInitHelper.initializeTestWorkManager(this); super.onCreate() }
    }

    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<NotepadApp>()

    @Test fun `text survives a rotation, and a shortcut makes only one note`() {
        val intent: Intent = LaunchRequest.newNote(app, NoteKind.NOTE)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            compose.field("Note").performTextInput("Before the rotation")
            scenario.recreate()
            compose.waitForText("Before the rotation")
            compose.field("Note").performTextInput(" and after")
            compose.waitFor { notes().singleOrNull()?.preview?.contains("after") == true }
            compose.clickIcon("Back")
            compose.waitForText("Notes")
        }
        assertEquals(1, notes().size)
        assertEquals(1, WorkManager.getInstance(app).getWorkInfosForUniqueWork("daily").get().size)
    }

    private fun notes() = runBlocking { app.container.repository.notes.first() }

    @Test fun `a start from the recent apps does not repeat the request`() {
        val intent = LaunchRequest.newNote(app, NoteKind.NOTE).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        ActivityScenario.launch<MainActivity>(intent).use {
            compose.waitForText("Notes")
            assertEquals(0, notes().size)
        }
    }
}
