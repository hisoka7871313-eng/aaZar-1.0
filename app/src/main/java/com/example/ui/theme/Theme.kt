package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AaZarDarkColorScheme = darkColorScheme(
    primary = AaZarBluePrimary,
    onPrimary = AaZarTextPrimary,
    primaryContainer = AaZarBlueContainer,
    onPrimaryContainer = AaZarBlueBright,
    secondary = AaZarCyanAccent,
    onSecondary = AaZarObsidian,
    secondaryContainer = AaZarCyanSoft,
    onSecondaryContainer = AaZarCyanAccent,
    tertiary = AaZarBlueBright,
    background = AaZarObsidian,
    onBackground = AaZarTextPrimary,
    surface = AaZarCharcoal,
    onSurface = AaZarTextPrimary,
    surfaceVariant = AaZarSurface,
    onSurfaceVariant = AaZarTextSecondary,
    surfaceContainerLowest = AaZarObsidian,
    surfaceContainerLow = AaZarCharcoal,
    surfaceContainer = AaZarSurface,
    surfaceContainerHigh = AaZarSurfaceElevated,
    surfaceContainerHighest = AaZarSurfaceHighest,
    outline = AaZarOutline,
    outlineVariant = AaZarOutline,
    error = AaZarDanger,
    onError = AaZarTextPrimary,
    errorContainer = AaZarDangerContainer,
    onErrorContainer = AaZarDanger
)

val AaZarShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun AaZarTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AaZarDarkColorScheme,
        typography = AaZarTypography,
        shapes = AaZarShapes,
        content = content
    )
}
