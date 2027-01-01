package nl.sielcken.launcheroo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** Dark, with accent colours taken from the wallpaper. */
@Composable
fun LauncherooTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = dynamicDarkColorScheme(LocalContext.current), content = content)
