package dev.malian.launcher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MalianScheme = darkColorScheme(
    primary = Color(0xFF5BD17A),
    onPrimary = Color(0xFF00210D),
    primaryContainer = Color(0xFF0F3D22),
    onPrimaryContainer = Color(0xFFB7F5CB),
    secondary = Color(0xFF9CC9A9),
    onSecondary = Color(0xFF0B2414),
    background = Color(0xFF0F1412),
    onBackground = Color(0xFFE2E8E4),
    surface = Color(0xFF161D1A),
    onSurface = Color(0xFFE2E8E4),
    surfaceVariant = Color(0xFF232E29),
    onSurfaceVariant = Color(0xFFB9C7BE),
    error = Color(0xFFFFB4AB),
)

@Composable
fun MalianTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MalianScheme, content = content)
}
