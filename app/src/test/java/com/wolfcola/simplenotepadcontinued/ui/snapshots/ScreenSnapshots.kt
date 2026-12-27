package com.wolfcola.simplenotepadcontinued.ui.snapshots

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.ThemeMode
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.ui.TestApp
import com.wolfcola.simplenotepadcontinued.ui.clickIcon
import com.wolfcola.simplenotepadcontinued.ui.clickText
import com.wolfcola.simplenotepadcontinued.ui.field
import com.wolfcola.simplenotepadcontinued.ui.waitForText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pictures of the real screens. They are in app/src/test/screenshots. After a planned change of the
 * UI, run recordRoborazziDebug and look at each new picture before you commit it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class ScreenSnapshots {
    @get:Rule val compose = createComposeRule()
    private val app = TestApp()
    private val night = AppSettings(dynamicColor = false, theme = ThemeMode.NIGHT.name)
    private val day = night.copy(theme = ThemeMode.DAY.name)

    /** A fixed date in the past, so that the pictures do not change from day to day. */
    private var time = 1_760_000_000_000L

    private fun fill() = runBlocking {
        val dao = app.repo.dao
        val home = app.repo.addFolder("Home", 6); app.repo.addFolder("Work", 2)
        suspend fun add(c: NoteContent, color: Int, folder: Long? = null) = app.repo.create(c, folder, time, color).also { time += 60_000 }
        add(NoteContent(NoteKind.NOTE, "Wi-Fi password", "guest / 1234"), 0).also { app.repo.setLocked(it, true) }
        add(NoteContent(NoteKind.NOTE, "", "Call the dentist on Monday"), 0)
        add(NoteContent(NoteKind.CHECKLIST, "Holiday", items = listOf(ItemContent("Passport", true), ItemContent("Sun cream", true))), 6)
        add(NoteContent(NoteKind.NOTE, "Banana bread", "3 bananas\n250 g flour\n100 g sugar\nBake for 60 minutes at 180 degrees."), 3, home)
        val shop = add(
            NoteContent(NoteKind.CHECKLIST, "Shopping list", items = listOf(
                ItemContent("Milk", priority = 3), ItemContent("Eggs", checked = true), ItemContent("Bread", priority = 1),
                ItemContent("Apples and pears for the cake on Sunday afternoon", priority = 2), ItemContent("Old coupon", struck = true),
            )), 4, home,
        )
        dao.setPinned(listOf(shop), true)
    }

    private fun show(s: AppSettings) { fill(); app.settings { s }; compose.setContent { app.Content(s) }; compose.waitForText("Shopping list") }
    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture() {
        compose.waitForIdle()
        captureScreenRoboImage(roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.005f)))
    }

    @Test fun listNight() {
        show(night)
        capture()
        val image = compose.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        // Points on the app bar, between the rows and at the bottom of the empty list.
        listOf(0.5f to 0.01f, 0.6f to 0.05f, 0.5f to 0.8f, 0.02f to 0.98f).forEach { (x, y) ->
            assertEquals("$x,$y", 0xFF000000.toInt(), image.getPixel((image.width * x).toInt(), (image.height * y).toInt()))
        }
    }
    @Test fun listDay() { show(day); capture() }
    @Test @Config(fontScale = 2f) fun listLargeText() { show(night); capture() }
    @Test @Config(qualifiers = "w900dp-h700dp-hdpi") fun listTablet() { show(night); compose.clickText("Shopping list"); compose.field("Item 1"); capture() }
    @Test fun menuNight() { show(night); compose.clickIcon("More options"); compose.waitForText("Settings"); capture() }

    @Test fun checklistNight() { show(night); compose.clickText("Shopping list"); compose.field("Item 1"); capture() }
    @Test fun checklistDay() { show(day); compose.clickText("Shopping list"); compose.field("Item 1"); capture() }
    @Test fun checklistColors() { show(night); compose.clickText("Shopping list"); compose.field("Item 1"); compose.clickIcon("More options"); compose.clickText("Color"); compose.waitForText("Color"); capture() }
    @Test fun noteRuledNight() { show(night.copy(ruledLines = true)); compose.clickText("Banana bread"); compose.field("Note"); capture() }
    @Test @Config(fontScale = 2f) fun noteLargeText() { show(day.copy(ruledLines = true)); compose.clickText("Banana bread"); compose.field("Note"); capture() }
    @Test fun settingsNight() { show(night); compose.clickIcon("More options"); compose.clickText("Settings"); compose.waitForText("Appearance"); capture() }
    @Test fun foldersDay() { show(day); compose.clickIcon("More options"); compose.clickText("Folders"); compose.waitForText("Work"); capture() }
    @Test fun reminderNight() {
        show(night); compose.clickText("Banana bread"); compose.field("Note"); compose.clickIcon("More options"); compose.clickText("Reminder")
        compose.waitForText("In 30 minutes"); capture()
    }
    @Test fun editorMenuNight() { show(night); compose.clickText("Banana bread"); compose.field("Note"); compose.clickIcon("More options"); compose.waitForText("Print"); capture() }
    @Test fun backupDay() {
        show(day); compose.clickIcon("More options"); compose.clickText("Settings"); compose.waitForText("Appearance")
        compose.onNodeWithText("Backup, import and export").performScrollTo().performClick(); compose.waitForText("Restore a backup"); capture()
    }
    @Test fun replaceNight() {
        show(night); compose.clickText("Banana bread"); compose.field("Note"); compose.clickIcon("More options"); compose.clickText("Find and replace")
        compose.waitForText("Replace with"); compose.onNode(hasText("Find in note") and hasSetTextAction()).performTextInput("an"); compose.waitForText("1 of 2"); capture()
    }
}
