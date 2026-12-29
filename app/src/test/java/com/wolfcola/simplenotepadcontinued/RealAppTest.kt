package com.wolfcola.simplenotepadcontinued

import com.wolfcola.simplenotepadcontinued.widget.AddItemActivity
import com.wolfcola.simplenotepadcontinued.ui.clickText
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.ItemContent
import org.junit.Assert.assertNotNull
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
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

    @Test fun `the add window of a widget adds more than one item and sets the alarm`() {
        val dao = app.container.repository.dao
        val id = runBlocking { app.container.repository.create(NoteContent(NoteKind.CHECKLIST, "Shop", items = listOf(ItemContent("Milk")))) }
        fun items() = runBlocking { dao.items(id) }
        ActivityScenario.launch<AddItemActivity>(AddItemActivity.intent(app, id)).use {
            compose.waitForText("Add to Shop")
            compose.onNode(hasSetTextAction()).performTextInput("Eggs")
            compose.clickText("In 1 hour")
            compose.waitForText("Each day")
            compose.clickText("Each day")
            compose.onNode(hasText("Add") and hasClickAction()).performClick()
            compose.waitForText("Added: Eggs")
            // The next item starts with no reminder.
            compose.onNode(hasSetTextAction()).performTextInput("Tea")
            compose.onNode(hasSetTextAction()).performImeAction()
            compose.waitForText("Added: Tea")
        }
        assertEquals(listOf("Milk", "Eggs", "Tea"), items().map { it.text })
        assertEquals(listOf(null, Repeat.DAILY, null), items().map { i -> i.repeat.takeIf { i.remindAt != null } })
        assertNotNull(runBlocking { dao.itemAlarm(items()[1].id) }?.alarm?.nextAt)
    }

    @Test fun `the add window closes if the checklist is locked`() {
        val id = runBlocking { app.container.repository.create(NoteContent(NoteKind.CHECKLIST, "Shop")).also { app.container.repository.setLocked(it, true) } }
        ActivityScenario.launch<AddItemActivity>(AddItemActivity.intent(app, id)).use { scenario ->
            // Robolectric does not remove the closed window. Thus the test reads the state of the activity.
            compose.waitFor { var closed = false; scenario.onActivity { closed = it.isFinishing }; closed }
        }
    }
}
