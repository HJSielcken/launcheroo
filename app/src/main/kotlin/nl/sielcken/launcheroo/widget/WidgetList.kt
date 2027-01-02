package nl.sielcken.launcheroo.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.UserManager
import android.util.DisplayMetrics
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.settings.fuzzySearch

private class WidgetChoice(
    val info: AppWidgetProviderInfo,
    val app: String,
    val name: String,
    val columns: Int,
    val rows: Int,
)

/** Every widget on the phone, sorted by app. */
private fun loadWidgets(context: Context, cellsOf: (AppWidgetProviderInfo) -> Pair<Int, Int>): List<WidgetChoice> {
    val manager = AppWidgetManager.getInstance(context)
    val packages = context.packageManager
    return context.getSystemService(UserManager::class.java).userProfiles
        .flatMap(manager::getInstalledProvidersForProfile)
        .map { info ->
            val app = try {
                packages.getApplicationLabel(packages.getApplicationInfo(info.provider.packageName, 0)).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                info.provider.packageName
            }
            val (columns, rows) = cellsOf(info)
            WidgetChoice(info, app, info.loadLabel(packages), columns, rows)
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.app })
}

/** The widgets that match [query], grouped by app. Apps open with a tap, and by themselves while searching. */
@Composable
fun WidgetList(
    /** A new number looks for new widgets and starts again at the top. */
    timesOpened: Int,
    query: String,
    cellsOf: (AppWidgetProviderInfo) -> Pair<Int, Int>,
    onPick: (AppWidgetProviderInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var widgets by remember { mutableStateOf(emptyList<WidgetChoice>()) }
    var opened by remember(timesOpened) { mutableStateOf(emptySet<String>()) }
    val list = rememberLazyListState()
    LaunchedEffect(timesOpened) {
        if (timesOpened == 0) return@LaunchedEffect
        list.scrollToItem(0)
        widgets = withContext(Dispatchers.Default) { loadWidgets(context, cellsOf) }
    }
    LaunchedEffect(query) { list.scrollToItem(0) }
    val groups = remember(widgets, query) {
        fuzzySearch(widgets, query, name = { it.app }, related = { it.name }).groupBy { it.app }
    }
    val insets = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues()
    LazyColumn(modifier.fillMaxSize().testTag("widget_list"), list, insets) {
        groups.forEach { (app, choices) ->
            val isOpen = query.isNotBlank() || app in opened
            item(key = app, contentType = "app") {
                AppRow(app, choices, isOpen) { opened = if (app in opened) opened - app else opened + app }
            }
            if (isOpen) items(choices, contentType = { "widget" }) { WidgetRow(it, onPick) }
        }
        if (groups.isEmpty() && query.isNotBlank()) {
            item {
                Text(
                    stringResource(R.string.nothing_found),
                    Modifier.padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    Color.Gray,
                )
            }
        }
    }
}

@Composable
private fun AppRow(app: String, widgets: List<WidgetChoice>, isOpen: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val info = widgets.first().info
    val dpi = (LocalDensity.current.density * DisplayMetrics.DENSITY_DEFAULT).toInt()
    val icon by loadImage(info.provider) { info.loadIcon(context, dpi) }
    val spokenCount = pluralStringResource(R.plurals.spoken_widgets, widgets.size, widgets.size)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .semantics {
                if (isOpen) collapse { onToggle(); true } else expand { onToggle(); true }
            }
            .padding(24.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Picture(icon, Modifier.size(40.dp))
        Text(app, Modifier.weight(1f).padding(horizontal = 16.dp), Color.White, fontSize = 16.sp)
        Text("${widgets.size}", Modifier.semantics { contentDescription = spokenCount }, Color.Gray)
        Image(
            painterResource(R.drawable.ic_expand), null,
            Modifier.padding(start = 12.dp).size(24.dp).rotate(if (isOpen) 180f else 0f),
        )
    }
}

@Composable
private fun WidgetRow(widget: WidgetChoice, onPick: (AppWidgetProviderInfo) -> Unit) {
    val context = LocalContext.current
    val preview by loadImage(widget) { widget.info.loadPreviewImage(context, 0) ?: widget.info.loadIcon(context, 0) }
    Row(
        Modifier.fillMaxWidth().clickable { onPick(widget.info) }.padding(24.dp, 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Picture(preview, Modifier.size(112.dp, 72.dp))
        Column(Modifier.padding(start = 16.dp)) {
            Text(widget.name, color = Color.White)
            Text(stringResource(R.string.widget_size, widget.columns, widget.rows), color = Color.Gray, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Picture(image: ImageBitmap?, modifier: Modifier) {
    if (image != null) Image(image, null, modifier, contentScale = ContentScale.Fit) else Spacer(modifier)
}

@Composable
private fun loadImage(key: Any, load: () -> Drawable?) = produceState<ImageBitmap?>(null, key) {
    value = withContext(Dispatchers.IO) {
        load()?.let {
            val scale = minOf(1f, MAX_IMAGE_PX / maxOf(it.intrinsicWidth, it.intrinsicHeight, 1))
            val width = (it.intrinsicWidth * scale).toInt().coerceAtLeast(1)
            val height = (it.intrinsicHeight * scale).toInt().coerceAtLeast(1)
            it.toBitmap(width, height).asImageBitmap()
        }
    }
}

private const val MAX_IMAGE_PX = 480f
