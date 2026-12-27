package com.wolfcola.simplenotepadcontinued.screenshots

import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.ItemContent
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.ThemeMode
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import com.wolfcola.simplenotepadcontinued.ui.TestApp
import com.wolfcola.simplenotepadcontinued.ui.clickIcon
import com.wolfcola.simplenotepadcontinued.ui.clickText
import com.wolfcola.simplenotepadcontinued.ui.field
import com.wolfcola.simplenotepadcontinued.ui.theme.NotepadTheme
import com.wolfcola.simplenotepadcontinued.ui.waitForText
import kotlinx.coroutines.runBlocking
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Makes the Google Play listing images from the real UI, in app/build/play-listing/:
 * ./gradlew :app:testDebugUnitTest -Pscreenshots
 *
 * The tests run in the order of their names: the frames (b) use the screens (a).
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w392dp-h784dp-xxhdpi")
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PlayListingImages {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val out = File(System.getProperty("notepad.screenshots.dir") ?: "build/play-listing")
    private fun file(name: String) = File(out, name).apply { parentFile?.mkdirs() }.absolutePath
    private val night = AppSettings(dynamicColor = false, theme = ThemeMode.NIGHT.name)
    private var time = 1_760_000_000_000L

    private fun shoot(name: String, settings: AppSettings = night, open: () -> Unit = {}) {
        val app = TestApp()
        runBlocking {
            suspend fun add(c: NoteContent, color: Int, folder: Long? = null) = app.repo.create(c, folder, time, color).also { time += 7_000_000 }
            val home = app.repo.addFolder("Home", 6); val work = app.repo.addFolder("Work", 2); app.repo.addFolder("Travel", 5)
            add(NoteContent(NoteKind.NOTE, "Bank details", "x"), 0).also { app.repo.setLocked(it, true) }
            add(NoteContent(NoteKind.NOTE, "Meeting notes", "New opening hours from May\nAsk Sam about the keys"), 2, work)
            add(NoteContent(NoteKind.CHECKLIST, "Weekend trip", items = listOf(ItemContent("Passport", true), ItemContent("Sun cream", true), ItemContent("Phone charger"))), 5)
            add(NoteContent(NoteKind.NOTE, "Banana bread", "3 ripe bananas\n250 g flour\n100 g sugar\n2 eggs\n\nBake for 60 minutes at 180 degrees."), 3, home)
            val shop = add(NoteContent(NoteKind.CHECKLIST, "Shopping list", items = listOf(
                ItemContent("Milk", priority = 3), ItemContent("Bread"), ItemContent("Apples", priority = 2), ItemContent("Coffee"),
                ItemContent("Eggs", checked = true), ItemContent("Butter", checked = true),
            )), 4, home)
            app.repo.dao.setPinned(listOf(shop), true)
        }
        app.settings { settings }
        compose.setContent { app.Content(settings) }
        compose.waitForText("Shopping list")
        open()
        compose.waitForIdle()
        captureScreenRoboImage(file("raw/$name.png"))
    }

    @Test fun a1() = shoot("01-notes")
    @Test fun a2() = shoot("02-checklist") { compose.clickText("Shopping list"); compose.field("Item 1") }
    @Test fun a3() = shoot("03-reminder") { compose.clickText("Banana bread"); compose.field("Note"); compose.clickIcon("More options"); compose.clickText("Reminder"); compose.waitForText("In 1 hour") }
    @Test fun a4() = shoot("04-day", night.copy(theme = ThemeMode.DAY.name, ruledLines = true)) { compose.clickText("Banana bread"); compose.field("Note") }

    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    @Test fun b_frames() {
        val frames = listOf(
            Triple("01-notes", "Notes in pure black", "Colors, folders, search and pinned notes."),
            Triple("02-checklist", "Fast checklists", "Drag, sort, and set a priority for each item."),
            Triple("03-reminder", "Simple reminders", "One time, or each day, week, month or year."),
            Triple("04-day", "Day theme too", "With ruled lines, your own font and your text size."),
        )
        val shots = frames.map { BitmapFactory.decodeFile(file("raw/${it.first}.png")).asImageBitmap() }
        var index by mutableIntStateOf(0)
        compose.setContent {
            Theme {
                Column(Modifier.fillMaxSize().background(Color.Black).padding(24.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    Text(frames[index].second, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Text(frames[index].third, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    val shape = RoundedCornerShape(24.dp)
                    Image(
                        shots[index], null,
                        Modifier.weight(1f).aspectRatio(shots[index].width / shots[index].height.toFloat(), matchHeightConstraintsFirst = true).clip(shape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
                    )
                }
            }
        }
        frames.indices.forEach { i -> index = i; compose.waitForIdle(); captureScreenRoboImage(file("phone-screenshots/${frames[i].first}.png")) }
    }

    @Composable
    private fun Theme(content: @Composable () -> Unit) = NotepadTheme(ThemeMode.NIGHT, true, false, night.accentArgb, content)

    /** The center 72 of the 108 units of the adaptive icon, as on a launcher. */
    @Composable
    private fun Icon(size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).clip(RoundedCornerShape(0.dp)), Alignment.Center) {
        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(size * 1.5f))
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(size * 1.5f))
    }

    @Config(qualifiers = "w512dp-h512dp-mdpi")
    @Test fun c_icon() { compose.setContent { Icon(512.dp) }; compose.waitForIdle(); captureScreenRoboImage(file("app-icon-512.png")) }

    @Config(qualifiers = "w1024dp-h500dp-mdpi")
    @Test fun d_featureGraphic() {
        compose.setContent {
            Theme {
                Row(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 64.dp), Arrangement.spacedBy(40.dp), Alignment.CenterVertically) {
                    val shape = RoundedCornerShape(48.dp)
                    Icon(220.dp, Modifier.clip(shape).border(2.dp, MaterialTheme.colorScheme.outlineVariant, shape))
                    Column(Modifier.fillMaxHeight(), Arrangement.Center) {
                        Text("Simple Notepad", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text("Continued", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                        Text("Notes and checklists. No ads. No Internet.", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage(file("feature-graphic-1024x500.png"))
    }
}
