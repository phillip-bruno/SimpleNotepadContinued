package com.wolfcola.simplenotepadcontinued.ui

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.inView
import com.wolfcola.simplenotepadcontinued.data.NoteView
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class AppFlowTest {
    @get:Rule val compose = createComposeRule()
    private val app = TestApp()

    @Before fun settings() = app.settings()

    private fun start() = compose.setContent {
        val s by app.container.settings.settings.collectAsStateWithLifecycle()
        app.Content(s ?: AppSettings())
    }

    private fun rows() = runBlocking { app.repo.notes.first() }

    @Test fun `a new note saves by itself and shows in the list`() {
        start()
        compose.clickIcon("New note")
        compose.field("Note").performTextInput("Buy bread")
        compose.waitFor { rows().singleOrNull()?.preview == "Buy bread" }
        compose.clickIcon("Back")
        compose.waitForText("Buy bread")
    }

    @Test fun `an empty new note is not kept`() {
        start()
        compose.clickIcon("New note")
        compose.field("Note")
        compose.clickIcon("Back")
        compose.waitFor { rows().isEmpty() }
    }

    @Test fun `text survives when the activity is created again`() {
        val id = app.note("Plan", "one")
        val restore = StateRestorationTester(compose)
        restore.setContent { app.Content(AppSettings(dynamicColor = false)) }
        compose.clickText("Plan")
        compose.field("Note").performTextReplacement("one two")
        restore.emulateSavedInstanceStateRestore()
        compose.waitFor { app.content(id)?.body == "one two" }
        compose.waitForText("one two")
    }

    @Test fun `undo and redo change the text`() {
        val id = app.note("Plan", "one")
        start()
        compose.clickText("Plan")
        compose.field("Note").performTextReplacement("changed")
        compose.waitFor { app.content(id)?.body == "changed" }
        compose.clickIcon("Undo")
        compose.waitFor { app.content(id)?.body == "one" }
        compose.onNodeWithContentDescription("Undo").assertIsNotEnabled()
        compose.clickIcon("Redo")
        compose.waitFor { app.content(id)?.body == "changed" }
    }

    @Test fun `swipe left deletes and Undo brings the note back`() {
        val id = app.note("Old note")
        start()
        compose.waitForText("Old note")
        compose.onNodeWithText("Old note").performTouchInput { swipeLeft() }
        compose.waitForText("Note moved to trash")
        assertEquals(1, rows().inView(NoteView.TRASH).size)
        compose.clickText("Undo")
        compose.waitFor { rows().inView(NoteView.ACTIVE).singleOrNull()?.id == id }
        compose.waitForText("Old note")
        compose.onNodeWithText("Old note").assertIsDisplayed()
    }

    @Test fun `swipe right archives`() {
        app.note("Old note")
        start()
        compose.waitForText("Old note")
        compose.onNodeWithText("Old note").performTouchInput { swipeRight() }
        compose.waitFor { rows().inView(NoteView.ARCHIVE).size == 1 }
        compose.waitForNoText("Old note")
    }

    @Test fun `search shows only matching notes`() {
        app.note("Shopping", "milk"); app.note("Work", "report")
        start()
        compose.clickIcon("Search")
        compose.onNode(hasSetTextAction()).performTextInput("MILK")
        compose.waitForNoText("Work")
        compose.onNodeWithText("Shopping").assertIsDisplayed()
    }

    @Test fun `enter makes a new checklist item`() {
        start()
        compose.clickIcon("New checklist")
        compose.field("Item 1").performTextInput("milk\n")
        compose.field("Item 2").performTextInput("eggs")
        compose.waitFor { rows().singleOrNull()?.itemCount == 2 }
        assertEquals(listOf("milk", "eggs"), app.content(rows().single().id)!!.items.map { it.text })
    }

    @Test fun `converts a note to a checklist and back with undo`() {
        val id = app.note("Shop", "milk\neggs")
        start()
        compose.clickText("Shop")
        compose.field("Note")
        compose.clickIcon("More options")
        compose.clickText("Convert to checklist")
        compose.waitFor { app.content(id)!!.items.map { it.text } == listOf("milk", "eggs") }
        compose.clickIcon("Undo")
        compose.waitFor { app.content(id)!!.let { it.kind == NoteKind.NOTE && it.body == "milk\neggs" } }
    }

    @Test fun `check all then undo is one step`() {
        val id = app.checklist("List", "a", "x b", "c")
        start()
        compose.clickText("List")
        compose.field("Item 3")
        compose.clickIcon("Checklist tools")
        compose.clickText("Check all")
        compose.waitFor { app.content(id)!!.items.all { it.checked } }
        compose.clickIcon("Undo")
        compose.waitFor { app.content(id)!!.items.map { it.checked } == listOf(false, true, false) }
    }

    @Test fun `selection moves notes to a new folder`() {
        app.note("One"); app.note("Two")
        runBlocking { app.repo.addFolder("Home", 3) }
        start()
        compose.waitForText("One")
        compose.onNodeWithText("One").performTouchInput { longClick() }
        compose.clickText("Two")
        compose.waitForText("2 selected")
        compose.clickIcon("Move to folder")
        compose.clickText("Home")
        compose.waitFor { rows().all { it.folderName == "Home" } }
        compose.waitForText("Home 2")
        assertTrue(rows().size == 2)
    }

    @Test fun `a checklist that the user clears item by item goes to the trash with all items`() {
        val id = app.checklist("", "Milk", "Eggs", "Bread")
        start()
        compose.clickText("Milk")
        repeat(3) { left ->
            compose.field("Item 1").performTextReplacement("")
            compose.waitFor { app.content(id)!!.items.count { it.text.isNotEmpty() } == 2 - left }
            if (left < 2) { compose.clickIcon("More options for Item 1"); compose.clickText("Delete") }
        }
        compose.clickIcon("Back")
        compose.waitFor { rows().single().trashedAt != null }
        assertEquals(listOf("Milk", "Eggs", "Bread"), app.content(id)!!.items.map { it.text })
    }
}
