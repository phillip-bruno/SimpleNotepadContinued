package com.wolfcola.simplenotepadcontinued.ui.lock

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.system.NoteLock
import com.wolfcola.simplenotepadcontinued.ui.common.AppIcon

/** Shown in place of a locked note or the locked app. */
@Composable
fun LockScreen(lock: NoteLock, note: Boolean, modifier: Modifier = Modifier, onUnlocked: () -> Unit) {
    val activity = LocalActivity.current
    fun ask() { activity?.let { lock.ask(it, lock.title(note), onUnlocked) } }
    // Ask one time for each visit. If the user cancels, the button is there.
    var asked by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (!asked) { asked = true; ask() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { asked = false }
    Column(modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        AppIcon(R.drawable.ic_lock, null, Modifier.size(48.dp), MaterialTheme.colorScheme.primary)
        Text(stringResource(if (note) R.string.locked_note else R.string.locked_app), Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.titleLarge)
        Button(::ask) { Text(stringResource(R.string.unlock)) }
    }
}
