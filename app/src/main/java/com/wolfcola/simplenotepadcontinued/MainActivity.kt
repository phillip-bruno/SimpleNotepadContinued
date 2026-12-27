package com.wolfcola.simplenotepadcontinued

import android.app.UiModeManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.rememberNavBackStack
import com.wolfcola.simplenotepadcontinued.data.ThemeMode
import com.wolfcola.simplenotepadcontinued.system.LaunchRequest
import com.wolfcola.simplenotepadcontinued.ui.App
import com.wolfcola.simplenotepadcontinued.ui.FoldersKey
import com.wolfcola.simplenotepadcontinued.ui.NotesKey
import com.wolfcola.simplenotepadcontinued.ui.lock.LockScreen
import com.wolfcola.simplenotepadcontinued.ui.theme.NotepadTheme
import com.wolfcola.simplenotepadcontinued.ui.theme.isNight
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val container get() = (application as NotepadApp).container

    /** What a widget, shortcut or notification wants to open. The app clears it after use. */
    private val request = MutableStateFlow<LaunchRequest?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        request.value = LaunchRequest.of(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(PENDING, request.value != null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // After a rotation, or a start from the recent apps, the intent is old. The app must not make a
        // second new note. But if the app lock was still closed, the request is not complete.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        val pending = savedInstanceState?.getBoolean(PENDING) ?: !fromRecents
        if (pending) request.value = LaunchRequest.of(intent)
        splash.setKeepOnScreenCondition { container.settings.settings.value == null }
        enableEdgeToEdge()
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val s = settings ?: return@setContent
            val night = isNight(s.themeMode)
            LaunchedEffect(night) {
                val style = if (night) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            // Android keeps this mode. Thus the next splash screen also has the correct color.
            LaunchedEffect(s.themeMode) {
                getSystemService(UiModeManager::class.java).setApplicationNightMode(
                    when (s.themeMode) {
                        ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                        ThemeMode.DAY -> UiModeManager.MODE_NIGHT_NO
                        ThemeMode.NIGHT -> UiModeManager.MODE_NIGHT_YES
                    },
                )
            }
            // The app lock also hides the text in the list of recent apps.
            LaunchedEffect(s.hideInRecents, s.appLock) { setRecentsScreenshotEnabled(!s.hideInRecents && !s.appLock) }
            NotepadTheme(s.themeMode, s.pureBlack, s.dynamicColor, s.accentArgb) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    val start = if (s.foldersEnabled && s.openFoldersOnStart) arrayOf(NotesKey(), FoldersKey) else arrayOf(NotesKey())
                    val backStack = rememberNavBackStack(*start)
                    if (s.appLock && !container.lock.appOpen && container.lock.isAvailable()) LockScreen(container.lock, note = false) { container.lock.openApp() }
                    else App(container, backStack, request)
                }
            }
        }
    }

    private companion object { const val PENDING = "pending" }
}
