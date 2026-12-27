package com.wolfcola.simplenotepadcontinued.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import com.wolfcola.simplenotepadcontinued.data.ThemeMode

/** Accent colors for when dynamic color is off. */
val AccentChoices: List<Pair<String, Long>> = listOf(
    "Amber" to 0xFFFFC94DL,
    "Lavender" to 0xFFB4C5FFL,
    "Teal" to 0xFF7FDBCAL,
    "Rose" to 0xFFFFB3C6L,
    "Green" to 0xFFA8E6A1L,
    "Neutral" to 0xFFE0E0E0L,
)

/** True when the night theme is on. The app setting can be different from the system setting. */
val LocalNight = staticCompositionLocalOf { false }

private fun Color.over(background: Color, alpha: Float) = copy(alpha = alpha).compositeOver(background)

private fun nightScheme(seed: Color): ColorScheme = darkColorScheme(
    primary = seed,
    onPrimary = seed.over(Color.Black, 0.18f),
    primaryContainer = seed.over(Color.Black, 0.30f),
    onPrimaryContainer = seed,
    secondary = seed.over(Color.White, 0.85f),
    onSecondary = seed.over(Color.Black, 0.18f),
    secondaryContainer = seed.over(Color.Black, 0.22f),
    onSecondaryContainer = seed,
    tertiary = seed.over(Color.White, 0.70f),
    onTertiary = seed.over(Color.Black, 0.18f),
    tertiaryContainer = seed.over(Color.Black, 0.30f),
    onTertiaryContainer = seed,
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF3A3B42),
)

/** The accents are light colors. Mix them with black to get sufficient contrast on white. */
private fun dayScheme(seed: Color): ColorScheme {
    val ink = seed.over(Color.Black, 0.42f)
    return lightColorScheme(
        primary = ink,
        onPrimary = Color.White,
        primaryContainer = seed.over(Color.White, 0.55f),
        onPrimaryContainer = seed.over(Color.Black, 0.20f),
        secondary = ink,
        onSecondary = Color.White,
        secondaryContainer = seed.over(Color.White, 0.40f),
        onSecondaryContainer = seed.over(Color.Black, 0.20f),
        tertiary = ink,
        onTertiary = Color.White,
        tertiaryContainer = seed.over(Color.White, 0.40f),
        onTertiaryContainer = seed.over(Color.Black, 0.20f),
        background = Color(0xFFFDFBFF),
        surface = Color(0xFFFDFBFF),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF7F5F9),
        surfaceContainer = Color(0xFFF2F0F4),
        surfaceContainerHigh = Color(0xFFECEAEE),
        surfaceContainerHighest = Color(0xFFE6E4E8),
        surfaceTint = Color.Transparent,
    )
}

/**
 * True AMOLED: every surface role is #000000, thus these pixels are off. Outlines of 1 dp and the
 * accent color show the structure, not gray containers. inverseSurface stays dark, so that a
 * snackbar is not a bright flash.
 */
fun ColorScheme.toAmoled(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceBright = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black,
    surfaceContainer = Color.Black,
    surfaceContainerHigh = Color.Black,
    surfaceContainerHighest = Color.Black,
    surfaceVariant = Color.Black,
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFF1A1A1A),
    inverseOnSurface = onSurface,
    inversePrimary = primary,
    scrim = Color.Black,
)

/** Night theme with pure black off: a black background with dark gray containers. */
fun ColorScheme.toDim(): ColorScheme {
    fun tint(alpha: Float) = primary.over(Color(0xFF0B0B0D), alpha)
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = tint(0.03f),
        surfaceContainer = tint(0.05f),
        surfaceContainerHigh = tint(0.07f),
        surfaceContainerHighest = tint(0.09f),
        surfaceTint = Color.Transparent,
        inverseSurface = Color(0xFF1A1A1A),
        inverseOnSurface = onSurface,
        inversePrimary = primary,
    )
}

@Composable
fun isNight(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DAY -> false
    ThemeMode.NIGHT -> true
}

@Composable
fun NotepadTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    pureBlack: Boolean = true,
    dynamicColor: Boolean = true,
    accentArgb: Long = AccentChoices.first().second,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val night = isNight(mode)
    val scheme = remember(context, night, pureBlack, dynamicColor, accentArgb) {
        when {
            !night -> if (dynamicColor) dynamicLightColorScheme(context) else dayScheme(Color(accentArgb))
            else -> (if (dynamicColor) dynamicDarkColorScheme(context) else nightScheme(Color(accentArgb)))
                .let { if (pureBlack) it.toAmoled() else it.toDim() }
        }
    }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive()) {
        CompositionLocalProvider(LocalNight provides night, LocalContentColor provides scheme.onBackground, content = content)
    }
}
