package com.wolfcola.simplenotepadcontinued.system

import android.app.Application
import android.content.pm.PackageManager
import androidx.lifecycle.LifecycleOwner
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NoteLockTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var time = 0L
    private val lock = NoteLock(context) { time }
    private val owner = object : LifecycleOwner { override val lifecycle get() = error("not used") }

    private fun leaveFor(ms: Long) { lock.onStop(owner); time += ms; lock.onStart(owner) }

    @Test fun `notes lock again after 30 seconds in the background`() {
        lock.openApp(); lock.openNote(1)
        leaveFor(20_000)
        assertTrue(lock.appOpen); assertEquals(setOf(1L), lock.openNotes)
        leaveFor(31_000)
        assertFalse(lock.appOpen); assertTrue(lock.openNotes.isEmpty())
    }

    @Test fun `the camera gets more time, but only one time`() {
        lock.openNote(1); lock.expectReturn()
        leaveFor(120_000)
        assertEquals(setOf(1L), lock.openNotes)
        leaveFor(120_000)
        assertTrue(lock.openNotes.isEmpty())
    }

    @Test fun `if the other app did not open, the usual limit applies`() {
        lock.openNote(1); lock.expectReturn()
        time += 60_000
        leaveFor(120_000)
        assertTrue(lock.openNotes.isEmpty())
    }

    /** The promise of the privacy policy. A new library could add the permission without a message. */
    @Test fun `the app has no Internet permission`() {
        val permissions = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
        assertTrue("$permissions", "android.permission.USE_BIOMETRIC" in permissions)
        assertFalse("$permissions", "android.permission.INTERNET" in permissions)
    }
}
