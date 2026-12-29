package com.wolfcola.simplenotepadcontinued.ui

import com.wolfcola.simplenotepadcontinued.data.ItemReminder
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import com.wolfcola.simplenotepadcontinued.reminder.WeekDays
import java.time.DayOfWeek
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasContentDescription
import com.wolfcola.simplenotepadcontinued.data.NotesRepository
import android.app.Application
import android.app.KeyguardManager
import android.content.Intent
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.test.core.app.ApplicationProvider
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class EditorToolsTest {
    @get:Rule val compose = createComposeRule()
    private val app = TestApp()

    @Before fun settings() = app.settings()

    private fun start() = compose.setContent {
        val s by app.container.settings.settings.collectAsStateWithLifecycle()
        app.Content(s ?: AppSettings())
    }

    private fun menu(item: String) {
        compose.clickIcon("More options")
        compose.waitForText(item)
        compose.onNodeWithText(item).performScrollTo()
        compose.clickText(item)
    }

    @Test fun `a locked note shows its text only after the phone lock`() {
        val id = app.note("Bank", "secret 1234")
        runBlocking { app.repo.setLocked(id, true) }
        shadowOf(ApplicationProvider.getApplicationContext<Application>().getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        start()
        compose.clickText("Bank")
        compose.waitForText("Unlock")
        compose.waitForNoText("secret 1234")
        app.container.lock.openNote(id)
        compose.waitForText("secret 1234")
        app.container.lock.closeNote(id)
        compose.waitForNoText("secret 1234")
    }

    @Test fun `a lock on the open note keeps the last words`() {
        val id = app.note("Bank", "old")
        shadowOf(ApplicationProvider.getApplicationContext<Application>().getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        start()
        compose.clickText("Bank")
        compose.field("Note").performTextReplacement("new words")
        menu("Lock note")
        compose.waitFor { runBlocking { app.repo.dao.note(id)!!.locked } }
        assertEquals("new words", app.content(id)?.body)
        assertTrue(runBlocking { app.repo.search("words").first() }.isEmpty())
    }

    @Test fun `a read-only note has no text field`() {
        app.note("Plan", "See https://example.com")
        start()
        compose.clickText("Plan")
        compose.field("Note")
        menu("Set to read-only")
        compose.waitFor { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().none { n -> n.toString().contains("example.com") } }
        compose.waitForText("See https://example.com")
        menu("Permit changes")
        compose.field("Note")
    }

    @Test fun `replace all is one undo step`() {
        val id = app.note("Plan", "Café and cafe")
        start()
        compose.clickText("Plan")
        compose.field("Note")
        menu("Find and replace")
        compose.waitForText("Replace with")
        compose.onNode(hasText("Find in note") and hasSetTextAction()).performTextInput("cafe")
        compose.onNode(hasText("Replace with") and hasSetTextAction()).performTextInput("tea")
        compose.waitForText("1 of 2")
        compose.clickText("Replace all")
        compose.waitFor { app.content(id)?.body == "tea and tea" }
        compose.clickIcon("Undo")
        compose.waitFor { app.content(id)?.body == "Café and cafe" }
    }

    @Test fun `an earlier version comes back and the last text is not lost`() {
        val id = app.note("Plan", "first")
        runBlocking { app.repo.save(id, NoteContent(NoteKind.NOTE, "Plan", "second")) }
        start()
        compose.clickText("Plan")
        compose.field("Note")
        menu("Earlier versions")
        compose.clickText("Plan\n\nfirst")
        compose.clickText("Restore this version")
        compose.waitFor { app.content(id)?.body == "first" }
        val versions = runBlocking { app.repo.dao.observeVersions(id).first() }.map { it.content }
        assertEquals(listOf("second", "first"), versions)
    }

    @Test fun `a change from a widget shows in the open note`() {
        val id = app.checklist("Shop", "Milk")
        start()
        compose.clickText("Shop")
        compose.field("Item 1")
        val item = runBlocking { app.repo.dao.items(id).single().id }
        runBlocking { app.repo.appendItems(id, listOf(ItemContent("Eggs"))); app.repo.dao.setChecked(item, true) }
        compose.field("Item 2")
        compose.field("Item 1").performTextInput("!")
        compose.waitFor { app.content(id)?.items?.size == 2 && app.content(id)?.items?.first()?.text?.contains("!") == true }
        assertTrue(app.content(id)!!.items.first().checked)
    }

    @Test fun `shared text goes to a new note or to the end of a note`() {
        val id = app.note("Links", "one")
        start()
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Page").putExtra(Intent.EXTRA_TEXT, "https://example.com")
        app.container.incoming.value = LaunchRequest.of(send) as LaunchRequest.Share
        compose.waitForText("Save to")
        compose.onNode(hasText("Links") and hasAnyAncestor(isDialog())).performClick()
        compose.waitFor { app.content(id)?.body == "one\n\nPage\nhttps://example.com" }
    }

    @Test fun `counts show words and characters`() {
        app.settings { it.copy(showCounts = true) }
        app.note("Plan", "Don't stop 😀")
        start()
        compose.clickText("Plan")
        compose.waitForText("2 words, 12 characters")
    }

    @Test fun `a frequent text goes into the note`() {
        val id = app.note("Mail", "Hi. ")
        runBlocking { app.repo.dao.putSnippet(com.wolfcola.simplenotepadcontinued.data.db.SnippetEntity(text = "Best regards")) }
        start()
        compose.clickText("Mail")
        compose.clickIcon("Insert")
        compose.clickText("Frequent text")
        compose.clickText("Best regards")
        compose.waitFor { app.content(id)?.body == "Hi. Best regards" }
    }

    @Test fun `a reminder from a preset is in the database`() {
        val id = app.note("Dentist")
        start()
        compose.clickText("Dentist")
        compose.field("Note")
        menu("Reminder")
        compose.clickText("Each week")
        compose.clickText("In 1 hour")
        compose.waitFor { runBlocking { app.repo.dao.reminder(id) }?.repeat?.name == "WEEKLY" }
        assertNotNull(runBlocking { app.repo.dao.reminder(id) }!!.nextAt)
    }

    @Test fun `a filtered checklist keeps the row that the user changes, and new rows`() {
        val id = app.checklist("Shop", "Milk", "Eggs", "Oat milk")
        start()
        compose.clickText("Shop")
        compose.field("Item 1")
        compose.clickIcon("Checklist tools")
        compose.clickText("Filter items")
        compose.waitForText("Filter items")
        compose.onNode(hasText("Filter items") and hasSetTextAction()).performTextInput("milk")
        compose.waitForNoText("Eggs")
        compose.field("Item 1").performTextReplacement("Butter")
        compose.waitFor { app.content(id)?.items?.map { it.text } == listOf("Butter", "Eggs", "Oat milk") }
        compose.field("Item 1").performTextInput("\n")
        compose.field("Item 2").performTextInput("Bread")
        compose.waitFor { app.content(id)?.items?.size == 4 }
        assertTrue(app.content(id)!!.items.any { it.text == "Eggs" })
    }

    @Test fun `a new item that is not on the screen gets the focus`() {
        app.settings { it.copy(checkedToBottom = true) }
        val id = app.checklist("Shop", "Milk", *Array(40) { "x Done $it" })
        start()
        compose.clickText("Shop")
        compose.field("Item 1")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("New item"))
        compose.clickText("New item")
        compose.waitFor { compose.onAllNodes(hasContentDescription("Item 2") and hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        compose.field("Item 2").performTextInput("Eggs")
        compose.waitFor { app.content(id)?.items?.get(1)?.text == "Eggs" }
    }

    @Test fun `a search with two words marks both words in the note`() {
        app.note("Shop", "eggs, bread, milk")
        start()
        compose.clickIcon("Search")
        compose.onNode(hasSetTextAction()).performTextInput("milk eggs")
        compose.clickText("Shop")
        compose.waitForText("1 of 2")
    }

    @Test fun `a note in the archive can move out of it`() {
        val id = app.note("Old", "x")
        runBlocking { app.repo.archive(listOf(id)) }
        start()
        compose.clickIcon("More options")
        compose.clickText("Archive")
        compose.clickText("Old")
        compose.field("Note")
        menu("Move out of archive")
        compose.waitFor { runBlocking { app.repo.dao.note(id)!!.archivedAt } == null }
    }

    @Test fun `text that is too long is refused`() {
        val id = app.note("Long", "short")
        start()
        compose.clickText("Long")
        compose.field("Note").performTextReplacement("a".repeat(NotesRepository.MAX_CHARS + 1))
        compose.waitForText("short")
        assertEquals("short", app.content(id)?.body)
    }

    @Config(qualifiers = "w1000dp-h800dp-xhdpi")
    @Test fun `on a tablet, delete closes the note and not the archive`() {
        val id = app.note("Open note", "text")
        start()
        compose.clickText("Open note")
        compose.field("Note")
        compose.onAllNodesWithContentDescription("More options").onFirst().performClick()
        compose.clickText("Archive")
        // Only the title field of the editor has this text now.
        compose.waitFor { compose.onAllNodes(hasText("Open note")).fetchSemanticsNodes().size == 1 }
        compose.onAllNodesWithContentDescription("More options").onLast().performClick()
        compose.waitForText("Delete")
        compose.onNodeWithText("Delete").performScrollTo()
        compose.clickText("Delete")
        compose.waitFor { runBlocking { app.repo.dao.note(id)!!.trashedAt } != null }
        compose.waitForText("Select a note")
        compose.waitForText("Archive")
    }

    private fun itemReminder(id: Long, item: Int = 0) = app.content(id)?.items?.getOrNull(item)?.reminder

    @Test fun `an item gets a reminder, and delete and Undo keep it`() {
        val id = app.checklist("Home", "Bins", "Milk")
        start()
        compose.clickText("Home")
        compose.field("Item 1")
        compose.clickIcon("More options for Bins")
        compose.clickText("Reminder")
        compose.clickText("Each week")
        compose.clickText("Mon"); compose.clickText("Thu")
        compose.clickText("Tomorrow at 9:00")
        compose.waitFor { itemReminder(id) != null }
        val reminder = itemReminder(id)!!
        assertEquals(Repeat.WEEKLY to WeekDays.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), reminder.repeat to reminder.days)
        compose.waitFor { runBlocking { app.repo.dao.itemAlarms() }.singleOrNull()?.alarm?.nextAt != null }
        compose.waitForText("Each week: Mon, Thu")

        compose.clickIcon("More options for Bins")
        compose.clickText("Delete")
        compose.waitFor { app.content(id)?.items?.size == 1 }
        compose.clickIcon("Undo")
        compose.waitFor { app.content(id)?.items?.size == 2 }
        assertEquals(reminder, itemReminder(id))

        // A touch on the line opens the same window.
        compose.clickText("Each week: Mon, Thu", part = true)
        compose.clickIcon("Remove reminder")
        compose.waitFor { itemReminder(id) == null }
        compose.waitFor { runBlocking { app.repo.dao.itemAlarms() }.isEmpty() }
    }

    @Test fun `the item reminder shows in a read-only list, and a touch does not open it`() {
        val id = runBlocking { app.repo.create(NoteContent(NoteKind.CHECKLIST, "Home", items = listOf(ItemContent("Bins", reminder = ItemReminder("2099-01-01T09:00", Repeat.DAILY))))) }
        runBlocking { app.repo.dao.setReadOnly(id, true) }
        start()
        compose.clickText("Home")
        compose.clickText("Each day", part = true)
        compose.waitForNoText("In 1 hour")
    }
}
