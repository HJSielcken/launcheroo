package nl.sielcken.launcheroo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val PanelColor = Color(0xFF121212)

/** For what floats over a panel, such as a folder in the drawer. */
val RaisedColor = Color(0xFF242424)
val FieldColor = Color(0xFF2E2E2E)
val AccentColor = Color(0xFFE2502F)

private val colors = darkColorScheme(
    primary = AccentColor,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF5C2013),
    onPrimaryContainer = Color.White,
    secondaryContainer = Color(0xFF4A2A22),
    onSecondaryContainer = Color.White,
    surface = PanelColor,
    surfaceContainerHigh = Color(0xFF1E1E1E),
    surfaceContainerHighest = FieldColor,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFB0B0B0),
    outline = Color(0xFF8A8A8A),
)

/** The same dark look and one accent colour for everything that opens over home. */
@Composable
fun LauncherooTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)
