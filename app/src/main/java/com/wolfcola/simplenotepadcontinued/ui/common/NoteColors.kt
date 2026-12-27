package com.wolfcola.simplenotepadcontinued.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.wolfcola.simplenotepadcontinued.R
import com.wolfcola.simplenotepadcontinued.ui.theme.LocalNight

/** A color for titles, folders and widgets. The contrast is a minimum of 4.5:1 on its background. */
class NoteColor(@param:StringRes val label: Int, val night: Color, val day: Color)

/** The database stores the index. Add new colors only at the end. Index 0 = no color. */
val NotePalette: List<NoteColor> = listOf(
    NoteColor(R.string.color_none, Color.White, Color.Black),
    NoteColor(R.string.color_red, Color(0xFFFF8A80), Color(0xFFB3261E)),
    NoteColor(R.string.color_orange, Color(0xFFFFB74D), Color(0xFF9A4600)),
    NoteColor(R.string.color_yellow, Color(0xFFFFEE58), Color(0xFF755B00)),
    NoteColor(R.string.color_green, Color(0xFF9CE29F), Color(0xFF1E6B26)),
    NoteColor(R.string.color_teal, Color(0xFF6FE0D3), Color(0xFF00695F)),
    NoteColor(R.string.color_blue, Color(0xFF90CAF9), Color(0xFF1259A5)),
    NoteColor(R.string.color_purple, Color(0xFFD0BCFF), Color(0xFF6A3FB5)),
    NoteColor(R.string.color_pink, Color(0xFFF8A5C8), Color(0xFFA3245E)),
)

/** Colors for checklist priorities: none, low, medium, high. */
val PriorityPalette: List<NoteColor> = listOf(
    NoteColor(R.string.priority_none, Color.Transparent, Color.Transparent),
    NoteColor(R.string.priority_low, Color(0xFF64B5F6), Color(0xFF1259A5)),
    NoteColor(R.string.priority_medium, Color(0xFFFFD54F), Color(0xFF8A6A00)),
    NoteColor(R.string.priority_high, Color(0xFFFF8A65), Color(0xFFB3261E)),
)

fun noteColorOf(index: Int): NoteColor = NotePalette.getOrElse(index) { NotePalette[0] }

/** The color for [index], or [none] for "no color". */
@Composable
@ReadOnlyComposable
fun noteColor(index: Int, none: Color): Color =
    if (index !in 1..NotePalette.lastIndex) none else NotePalette[index].let { if (LocalNight.current) it.night else it.day }

@Composable
@ReadOnlyComposable
fun priorityColor(priority: Int): Color =
    PriorityPalette.getOrElse(priority) { PriorityPalette[0] }.let { if (LocalNight.current) it.night else it.day }
