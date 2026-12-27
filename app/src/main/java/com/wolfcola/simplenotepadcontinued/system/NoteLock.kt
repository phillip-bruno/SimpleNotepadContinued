package com.wolfcola.simplenotepadcontinued.system

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.wolfcola.simplenotepadcontinued.R

/**
 * Knows what the user unlocked with the fingerprint, face or PIN of the phone. The lock hides
 * notes. It does not encrypt them: Android already encrypts the storage of the phone.
 */
class NoteLock(private val context: Context, private val clock: () -> Long = SystemClock::elapsedRealtime) : DefaultLifecycleObserver {
    var appOpen by mutableStateOf(false)
        private set
    var openNotes by mutableStateOf(emptySet<Long>())
        private set

    private var leftAt: Long? = null
    private var otherAppAt: Long? = null
    private var limit = LIMIT_MS

    /** Without a screen lock on the phone there is nothing to ask for. */
    fun isAvailable(): Boolean = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun openApp() { appOpen = true }
    fun openNote(id: Long) { openNotes = openNotes + id }
    fun closeNote(id: Long) { openNotes = openNotes - id }

    /** Call this before the app opens the camera or a file picker. These can take longer than the usual limit. */
    fun expectReturn() { otherAppAt = clock() }

    override fun onStop(owner: LifecycleOwner) {
        // The other app must open immediately. If not, it did not open, or it was only a small window
        // above this app, and the user leaves now for a different reason.
        limit = if (otherAppAt.let { it != null && clock() - it < OPEN_TIME_MS }) OTHER_APP_LIMIT_MS else LIMIT_MS
        otherAppAt = null
        leftAt = clock()
    }

    override fun onStart(owner: LifecycleOwner) {
        leftAt?.let { if (clock() - it > limit) { appOpen = false; openNotes = emptySet() } }
        leftAt = null
    }

    /** Shows the unlock window of Android. */
    fun ask(activity: Activity, title: String, onSuccess: () -> Unit) {
        if (!isAvailable()) { onSuccess(); return }
        BiometricPrompt.Builder(activity).setTitle(title)
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
            .build()
            .authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            })
    }

    fun title(note: Boolean): String = context.getString(if (note) R.string.unlock_note else R.string.unlock_app)

    companion object {
        const val LIMIT_MS = 30_000L
        const val OPEN_TIME_MS = 10_000L
        const val OTHER_APP_LIMIT_MS = 600_000L
    }
}
