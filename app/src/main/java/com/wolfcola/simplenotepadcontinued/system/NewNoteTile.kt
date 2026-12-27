package com.wolfcola.simplenotepadcontinued.system

import android.app.PendingIntent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind

/** Quick Settings tile: New note. The phone must be unlocked first. */
class NewNoteTile : TileService() {
    override fun onStartListening() {
        qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() }
    }

    override fun onClick() {
        val open = Runnable {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, LaunchRequest.newNote(this, NoteKind.NOTE), PendingIntent.FLAG_IMMUTABLE),
            )
        }
        if (isLocked) unlockAndRun(open) else open.run()
    }
}
