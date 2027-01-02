package nl.sielcken.launcheroo.drawer

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.apps.renderFolderIcon
import nl.sielcken.launcheroo.ui.LabelStyle
import nl.sielcken.launcheroo.ui.shrinksWhenPressed
import nl.sielcken.launcheroo.ui.toAndroid

/** A folder in the app drawer. [onOpen] gets the place of its icon. */
@Composable
fun FolderCell(name: String, apps: List<App>, icons: IconStore, onOpen: (android.graphics.Rect) -> Unit, modifier: Modifier) {
    val style = icons.style
    val preview = apps.take(4)
    val picture by produceState<ImageBitmap?>(null, preview, style) {
        value = withContext(Dispatchers.Default) {
            renderFolderIcon(style.sizePx, preview.map { icons.get(it) }).asImageBitmap()
        }
    }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val touches = remember { MutableInteractionSource() }
    val spoken = stringResource(R.string.spoken_folder, name)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.clickable(touches, indication = null) { onOpen(bounds.toAndroid()) },
    ) {
        Spacer(Modifier.height(4.dp))
        val size = with(LocalDensity.current) { style.sizePx.toDp() }
        val iconModifier = Modifier.size(size).onGloballyPositioned { bounds = it.boundsInRoot() }.shrinksWhenPressed(touches)
        picture?.let { Image(it, contentDescription = null, modifier = iconModifier) } ?: Spacer(iconModifier)
        BasicText(
            name,
            style = LabelStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(2.dp).semantics { contentDescription = spoken },
        )
    }
}
