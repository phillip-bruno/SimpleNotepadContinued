package com.wolfcola.simplenotepadcontinued.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.datastore.preferences.core.stringPreferencesKey
import com.wolfcola.simplenotepadcontinued.ui.common.NotePalette
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class WidgetText { AUTO, WHITE, BLACK }

/** The settings of one widget on the home screen. */
@Serializable
data class WidgetConfig(
    /** The note of a note widget. */
    val noteId: Long? = null,
    /** The folder of a list widget. null = all notes. */
    val folderId: Long? = null,
    val background: Int = BLACK,
    /** 0 = transparent, 100 = solid. */
    val opacity: Int = 100,
    val textColor: WidgetText = WidgetText.AUTO,
    val textScale: Float = 1f,
    val showTitle: Boolean = true,
    /** "Add item" in the widget of a checklist. */
    val showAdd: Boolean = true,
) {
    fun backgroundColor(): Color = solid().copy(alpha = opacity.coerceIn(0, 100) / 100f)

    private fun solid(): Color = when (background) {
        BLACK -> Color.Black
        WHITE -> Color.White
        else -> NotePalette.getOrNull(background)?.night ?: Color.Black
    }

    /** On a transparent widget the wallpaper is the background. White is the usual color there. */
    fun contentColor(): Color = when (textColor) {
        WidgetText.WHITE -> Color.White
        WidgetText.BLACK -> Color.Black
        WidgetText.AUTO -> if (opacity >= 50 && solid().luminance() > 0.35f) Color.Black else Color.White
    }

    companion object {
        const val BLACK = 0
        const val WHITE = -1
        /** Black, white, then the colors of the notes. */
        val BACKGROUNDS = listOf(BLACK, WHITE) + (1..NotePalette.lastIndex)

        val KEY = stringPreferencesKey("config")
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        fun decode(text: String?): WidgetConfig =
            text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() } ?: WidgetConfig()
        fun encode(config: WidgetConfig): String = json.encodeToString(serializer(), config)
    }
}
