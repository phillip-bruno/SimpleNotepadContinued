package com.wolfcola.simplenotepadcontinued.widget

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition

class WidgetUpdater(private val context: Context) {
    suspend fun updateAll() {
        // A problem in one widget must not stop the app or the other widgets.
        listOf(NoteWidget(), ListWidget()).forEach { widget ->
            runCatching { widget.updateAll(context) }.onFailure { Log.w("WidgetUpdater", "update failed", it) }
        }
    }

    suspend fun config(id: GlanceId): WidgetConfig =
        WidgetConfig.decode(NewNoteWidget().getAppWidgetState<Preferences>(context, id)[WidgetConfig.KEY])

    /** Returns the settings and the type of the widget. */
    fun widgetOf(appWidgetId: Int): Pair<GlanceId, GlanceAppWidget>? {
        val manager = android.appwidget.AppWidgetManager.getInstance(context)
        val widget = when (manager.getAppWidgetInfo(appWidgetId)?.provider?.className) {
            NoteWidgetReceiver::class.java.name -> NoteWidget()
            ListWidgetReceiver::class.java.name -> ListWidget()
            NewNoteWidgetReceiver::class.java.name -> NewNoteWidget()
            else -> return null
        }
        return GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) to widget
    }

    suspend fun save(id: GlanceId, widget: GlanceAppWidget, config: WidgetConfig) {
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { prefs ->
            prefs.toMutablePreferences().apply { this[WidgetConfig.KEY] = WidgetConfig.encode(config) }
        }
        widget.update(context, id)
    }
}
