package com.wolfcola.simplenotepadcontinued.ui

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.wolfcola.simplenotepadcontinued.AppContainer
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.data.db.NotesDatabase
import com.wolfcola.simplenotepadcontinued.ui.theme.NotepadTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.time.LocalDateTime

/** The real app with a database in memory. */
class TestApp(clock: () -> LocalDateTime = LocalDateTime::now) {
    val container: AppContainer = ApplicationProvider.getApplicationContext<Application>().let { AppContainer(it, NotesDatabase.inMemory(it), clock) }
    val repo get() = container.repository

    /** Fixed colors: a test must not depend on the wallpaper. */
    fun settings(change: (AppSettings) -> AppSettings = { it }) = runBlocking {
        val target = change(AppSettings(dynamicColor = false))
        container.settings.update { target }
        container.settings.settings.first { it == target }
        Unit
    }

    fun note(title: String, body: String = "", folderId: Long? = null) =
        runBlocking { repo.create(NoteContent(NoteKind.NOTE, title, body), folderId) }

    fun checklist(title: String, vararg items: String, folderId: Long? = null) = runBlocking {
        repo.create(NoteContent(NoteKind.CHECKLIST, title, items = items.map { ItemContent(it.removePrefix("x "), checked = it.startsWith("x ")) }), folderId)
    }

    fun content(id: Long) = runBlocking { repo.load(id)?.second }

    @Composable
    fun Content(settings: AppSettings) = NotepadTheme(settings.themeMode, settings.pureBlack, settings.dynamicColor, settings.accentArgb) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { App(container) }
    }
}

const val WAIT_MS = 10_000L

/** Waits for a condition that is not in the UI, for example a database write. The delay of the autosave uses the main thread. */
fun ComposeTestRule.waitFor(condition: () -> Boolean) {
    val end = System.nanoTime() + WAIT_MS * 1_000_000
    while (true) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        waitForIdle()
        if (condition()) return
        check(System.nanoTime() < end) { "The condition is not true after $WAIT_MS ms" }
        Thread.sleep(10)
    }
}

fun ComposeTestRule.waitForText(text: String) = waitFor { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
fun ComposeTestRule.waitForNoText(text: String) = waitFor { onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
fun ComposeTestRule.clickText(text: String, part: Boolean = false) { waitForText(text); onAllNodesWithText(text, substring = part).onFirst().performClick() }
fun ComposeTestRule.clickIcon(description: String) {
    waitFor { onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
    onAllNodesWithContentDescription(description).onFirst().performClick()
}
fun ComposeTestRule.field(label: String) = run {
    waitFor { onAllNodes(hasContentDescription(label) and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
    onNode(hasContentDescription(label) and hasSetTextAction())
}
