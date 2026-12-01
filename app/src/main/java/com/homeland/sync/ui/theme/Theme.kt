package com.homeland.sync.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Forest,
    onPrimary = Color.White,
    primaryContainer = ForestLight,
    onPrimaryContainer = Color(0xFF002015),
    secondary = Amber,
    onSecondary = Color(0xFF2C1600),
    secondaryContainer = Color(0xFFFFDDBB),
    onSecondaryContainer = Color(0xFF2C1600),
    background = Cream,
    onBackground = Ink,
    surface = Cream,
    onSurface = Ink,
    surfaceVariant = Sage,
    onSurfaceVariant = Color(0xFF424844),
    outline = Color(0xFF727974),
)

private val DarkColors = darkColorScheme(
    primary = DarkForest,
    onPrimary = Color(0xFF003827),
    primaryContainer = DarkForestContainer,
    onPrimaryContainer = Color(0xFFB8E6D1),
    secondary = Amber,
    onSecondary = Color(0xFF2C1600),
    secondaryContainer = Color(0xFF5B3B14),
    onSecondaryContainer = Color(0xFFFFDDBB),
    background = DarkCream,
    onBackground = Color(0xFFE1E3DF),
    surface = DarkCream,
    onSurface = Color(0xFFE1E3DF),
    surfaceVariant = DarkSurface,
    onSurfaceVariant = Color(0xFFC1C9C2),
    outline = Color(0xFF8B938C),
)

@Composable
fun HomeLandTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        content = content,
    )
}
