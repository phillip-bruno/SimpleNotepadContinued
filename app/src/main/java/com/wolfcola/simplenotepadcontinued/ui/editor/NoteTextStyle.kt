package com.wolfcola.simplenotepadcontinued.ui.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.wolfcola.simplenotepadcontinued.data.AppSettings
import com.wolfcola.simplenotepadcontinued.data.NoteFont

/** The font and size of note text. The system font size is also applied, because the size is in sp. */
@Composable
fun noteTextStyle(settings: AppSettings, custom: FontFamily? = null): TextStyle {
    val base = MaterialTheme.typography.bodyLarge
    return base.copy(
        fontFamily = when (settings.noteFont) {
            NoteFont.DEFAULT -> base.fontFamily
            NoteFont.SERIF -> FontFamily.Serif
            NoteFont.MONO -> FontFamily.Monospace
            NoteFont.CUSTOM -> custom ?: base.fontFamily
        },
        fontSize = base.fontSize * settings.textScale,
        lineHeight = base.lineHeight * settings.textScale,
    )
}
