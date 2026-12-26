package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val JjElevatedHighest = Color(0xFF242134)

private val JjDarkColorScheme = darkColorScheme(
    primary = JjGold,
    onPrimary = JjObsidian,
    primaryContainer = JjAmberSoft,
    onPrimaryContainer = JjGoldGlow,
    secondary = JjCyan,
    onSecondary = JjObsidian,
    secondaryContainer = Color(0xFF082830),
    onSecondaryContainer = JjCyan,
    tertiary = JjOrange,
    onTertiary = JjObsidian,
    tertiaryContainer = Color(0xFF381906),
    onTertiaryContainer = JjGold,
    background = JjObsidian,
    onBackground = JjTextPrimary,
    surface = JjSurface,
    onSurface = JjTextPrimary,
    surfaceVariant = JjSurfaceElevated,
    onSurfaceVariant = JjTextSecondary,
    surfaceContainerLowest = JjObsidian,
    surfaceContainerLow = JjSurface,
    surfaceContainer = JjSurfaceElevated,
    surfaceContainerHigh = JjSurfaceGlass,
    surfaceContainerHighest = JjElevatedHighest,
    outline = JjOutline,
    outlineVariant = JjOutlineSubtle,
    error = JjRed,
    onError = JjTextPrimary
)

val JjShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PulseHudTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JjDarkColorScheme,
        typography = PulseHudTypography,
        shapes = JjShapes,
        content = content
    )
}
