package com.wolfcola.simplenotepadcontinued.widget

import com.wolfcola.simplenotepadcontinued.ui.common.formatWhen
import com.wolfcola.simplenotepadcontinued.data.db.Repeat
import org.junit.Assert.assertFalse
import java.time.ZoneId
import java.time.LocalDateTime
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasTextEqualTo
import androidx.test.core.app.ApplicationProvider
import com.wolfcola.simplenotepadcontinued.data.db.ChecklistItemEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteEntity
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WidgetTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val note = NoteEntity(1, "u", title = "Bank", body = "secret\nline two", createdAt = 0, updatedAt = 0)

    private fun check(data: NoteWidgetData, config: WidgetConfig = WidgetConfig(1), shown: List<String>, hidden: List<String> = emptyList()) = runGlanceAppWidgetUnitTest {
        setContext(context)
        provideComposable { NoteWidgetContent(config, data) }
        shown.forEach { onNode(hasTextEqualTo(it)).assertExists() }
        hidden.forEach { onNode(hasTextEqualTo(it)).assertDoesNotExist() }
    }

    @Test fun `shows title and text`() = check(NoteWidgetData(note, emptyList()), shown = listOf("Bank", "secret", "line two"))

    @Test fun `hides the title`() = check(NoteWidgetData(note, emptyList()), WidgetConfig(1, showTitle = false), listOf("secret"), listOf("Bank"))

    @Test fun `a locked note hides its text`() = check(NoteWidgetData(note.copy(locked = true), emptyList()), shown = listOf("Bank", "Locked note"), hidden = listOf("secret"))

    @Test fun `a locked checklist hides its items`() = check(
        NoteWidgetData(note.copy(locked = true, kind = NoteKind.CHECKLIST, body = ""), listOf(ChecklistItemEntity(1, 1, "Milk", position = 0))),
        shown = listOf("Locked note"), hidden = listOf("Milk"),
    )

    @Test fun `a note in the trash is not shown`() = check(NoteWidgetData(note.copy(trashedAt = 1), emptyList()), shown = emptyList(), hidden = listOf("Bank", "secret"))

    @Test fun `text has contrast on each background`() {
        assertEquals(Color.White, WidgetConfig().contentColor())
        WidgetConfig.BACKGROUNDS.drop(1).forEach { assertEquals(Color.Black, WidgetConfig(background = it).contentColor()) }
        assertEquals(Color.White, WidgetConfig(background = WidgetConfig.WHITE, opacity = 0).contentColor())
    }

    @Test fun `settings survive storage and damage`() {
        val config = WidgetConfig(5, 2, 3, 40, WidgetText.BLACK, 1.5f, false)
        assertEquals(config, WidgetConfig.decode(WidgetConfig.encode(config)))
        assertEquals(WidgetConfig(), WidgetConfig.decode("{bad"))
    }

    private val list = note.copy(kind = NoteKind.CHECKLIST, title = "Shop", body = "")
    private val milk = ChecklistItemEntity(1, 1, "Milk", position = 0)

    @Test fun `only a checklist that the user can change has the add button`() {
        check(NoteWidgetData(list, listOf(milk)), shown = listOf("Shop", "Add item"))
        check(NoteWidgetData(list, emptyList()), shown = listOf("Add item"))
        check(NoteWidgetData(note, emptyList()), shown = listOf("Bank"), hidden = listOf("Add item"))
        check(NoteWidgetData(list.copy(locked = true), listOf(milk)), shown = listOf("Shop"), hidden = listOf("Add item"))
        check(NoteWidgetData(list.copy(readOnly = true), listOf(milk)), shown = listOf("Shop"), hidden = listOf("Add item"))
        check(NoteWidgetData(list, listOf(milk)), WidgetConfig(1, showAdd = false), listOf("Shop"), listOf("Add item"))
    }

    @Test fun `shows the next reminder of an item`() {
        val at = LocalDateTime.of(2099, 1, 1, 9, 0)
        val time = formatWhen(context, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val once = milk.copy(remindAt = at.toString())
        val yearly = once.copy(repeat = Repeat.YEARLY)
        check(NoteWidgetData(list, listOf(once)), shown = listOf(time))
        check(NoteWidgetData(list, listOf(yearly.copy(checked = true))), shown = listOf("$time · Each year"))
        check(NoteWidgetData(list, listOf(once.copy(checked = true))), shown = listOf("Shop"), hidden = listOf(time))
        val past = LocalDateTime.of(2025, 5, 1, 9, 0)
        check(
            NoteWidgetData(list, listOf(milk.copy(remindAt = past.toString()))), shown = listOf("Shop"),
            hidden = listOf(formatWhen(context, past.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())),
        )
    }

    @Test fun `each checklist has its own add intent`() {
        assertFalse(AddItemActivity.intent(context, 1).filterEquals(AddItemActivity.intent(context, 2)))
    }
}
