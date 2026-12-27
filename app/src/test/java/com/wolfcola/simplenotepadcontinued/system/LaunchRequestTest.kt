package com.wolfcola.simplenotepadcontinued.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LaunchRequestTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun `reads its own intents`() {
        assertEquals(LaunchRequest.OpenNote(7), LaunchRequest.of(LaunchRequest.openNote(context, 7)))
        assertEquals(LaunchRequest.OpenFolder(3), LaunchRequest.of(LaunchRequest.openFolder(context, 3)))
        assertEquals(LaunchRequest.NewNote(NoteKind.CHECKLIST, 3), LaunchRequest.of(LaunchRequest.newNote(context, NoteKind.CHECKLIST, 3)))
        assertEquals(LaunchRequest.NewNote(NoteKind.NOTE), LaunchRequest.of(LaunchRequest.newNote(context, NoteKind.NOTE)))
    }

    @Test fun `ignores other intents`() {
        assertNull(LaunchRequest.of(Intent(Intent.ACTION_MAIN)))
        assertNull(LaunchRequest.of(Intent(Intent.ACTION_VIEW, Uri.parse("notepad:note/x"))))
        assertNull(LaunchRequest.of(Intent(Intent.ACTION_VIEW, Uri.parse("notepad:"))))
        assertNull(LaunchRequest.of(Intent(Intent.ACTION_VIEW, Uri.parse("https://a.b/note/1"))))
    }
}
