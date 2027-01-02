package nl.sielcken.launcheroo.ui

import android.graphics.Typeface
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconStore

val PanelColor = Color(0xFF121212)
val AccentColor = Color(0xFFD64526)
private val condensed = FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
val LabelStyle = TextStyle(color = Color.White, fontSize = 13.sp, fontFamily = condensed, textAlign = TextAlign.Center)

/** Opens an app; the view and bounds say where the launch animation starts. */
typealias LaunchFromView = (App, View, android.graphics.Rect) -> Unit

@Composable
fun AppCell(
    app: App,
    icons: IconStore,
    onLaunch: LaunchFromView,
    onLongPress: (App) -> Unit,
    modifier: Modifier = Modifier,
    labelLines: Int = 1,
) {
    val view = LocalView.current
    val style = icons.style
    val iconSize = with(LocalDensity.current) { style.sizePx.toDp() }
    val icon by produceState(icons.cached(app), app, style) { value = icons.get(app) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.combinedClickable(
            hapticFeedbackEnabled = false, // The drag layer gives its own feedback.
            onLongClick = { onLongPress(app) },
            onClick = {
                onLaunch(
                    app,
                    view,
                    android.graphics.Rect(
                        bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt(),
                    ),
                )
            },
        ),
    ) {
        Spacer(Modifier.height(4.dp))
        val iconModifier = Modifier.size(iconSize).onGloballyPositioned { bounds = it.boundsInRoot() }
        icon?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = iconModifier) }
            ?: Spacer(iconModifier)
        BasicText(
            text = app.label,
            style = LabelStyle,
            maxLines = labelLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
        )
    }
}
