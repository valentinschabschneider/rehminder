package com.valentinschabschneider.rehminder.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.valentinschabschneider.rehminder.Device

// The colors of a roe deer in the forest. Green is for what can be done, fawn for what is urgent.
internal val Forest = Color(0xFF1F5B3F)
internal val Fawn = Color(0xFF7A4420)
internal val FawnSpot = Color(0xFF93592F)

private val LightColors = lightColorScheme(
    primary = Forest,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9EADF),
    onPrimaryContainer = Color(0xFF123B28),
    secondary = Fawn,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9EADF),
    onSecondaryContainer = Color(0xFF123B28),
    tertiary = Fawn,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF7E2D0),
    onTertiaryContainer = Color(0xFF5E3212),
    background = Color(0xFFF1F5F1),
    onBackground = Color(0xFF16201A),
    surface = Color(0xFFF1F5F1),
    onSurface = Color(0xFF16201A),
    surfaceVariant = Color(0xFFE1E9E2),
    onSurfaceVariant = Color(0xFF4A574F),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAF8),
    surfaceContainer = Color(0xFFEBF1EC),
    surfaceContainerHigh = Color(0xFFE6EDE7),
    surfaceContainerHighest = Color(0xFFE1E9E2),
    outline = Color(0xFF738078),
    outlineVariant = Color(0xFFD5DED6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9CD2B4),
    onPrimary = Color(0xFF05371F),
    primaryContainer = Color(0xFF24432F),
    onPrimaryContainer = Color(0xFFD0EBDA),
    secondary = Color(0xFFF0BC96),
    onSecondary = Color(0xFF4A2507),
    secondaryContainer = Color(0xFF24432F),
    onSecondaryContainer = Color(0xFFD0EBDA),
    tertiary = Color(0xFFF0BC96),
    onTertiary = Color(0xFF4A2507),
    tertiaryContainer = Color(0xFF55300F),
    onTertiaryContainer = Color(0xFFFBDDC6),
    background = Color(0xFF101512),
    onBackground = Color(0xFFE0E7E1),
    surface = Color(0xFF101512),
    onSurface = Color(0xFFE0E7E1),
    surfaceVariant = Color(0xFF2B352E),
    onSurfaceVariant = Color(0xFFB4C1B8),
    surfaceContainerLowest = Color(0xFF0B0F0C),
    surfaceContainerLow = Color(0xFF171D19),
    surfaceContainer = Color(0xFF1B221D),
    surfaceContainerHigh = Color(0xFF242C26),
    surfaceContainerHighest = Color(0xFF2E3730),
    outline = Color(0xFF84918A),
    outlineVariant = Color(0xFF39443C),
)

internal val LocalDevice = staticCompositionLocalOf<Device> { error("No device provided") }

@Composable
fun RehminderTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
