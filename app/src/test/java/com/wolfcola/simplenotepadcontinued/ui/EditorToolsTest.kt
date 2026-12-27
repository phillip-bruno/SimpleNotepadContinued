package com.wolfcola.simplenotepadcontinued.ui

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
}
