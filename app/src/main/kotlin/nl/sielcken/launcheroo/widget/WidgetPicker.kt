package nl.sielcken.launcheroo.widget

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.UserManager
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.ui.LauncherooTheme
import nl.sielcken.launcheroo.ui.Panel
import nl.sielcken.launcheroo.ui.PanelColor
import nl.sielcken.launcheroo.ui.panelChanged

private class WidgetChoice(
    val info: AppWidgetProviderInfo,
    val app: String,
    val name: String,
    val columns: Int,
    val rows: Int,
)

/** A full-screen list of every widget on the phone, grouped by app. */
@SuppressLint("ViewConstructor")
class WidgetPicker(
    context: Context,
    /** Columns and rows a widget will take. */
    private val cellsOf: (AppWidgetProviderInfo) -> Pair<Int, Int>,
    private val onPick: (AppWidgetProviderInfo) -> Unit,
) : FrameLayout(context), Panel {

    override var isOpen by mutableStateOf(false)
        private set

    init {
        visibility = GONE
        isClickable = true
        accessibilityPaneTitle = context.getString(R.string.widgets)
        addView(ComposeView(context).apply { setContent { if (isOpen) LauncherooTheme { this@WidgetPicker.Content() } } })
    }

    fun open() {
        isOpen = true
        visibility = VISIBLE
        panelChanged()
    }

    fun close() {
        isOpen = false
        panelChanged()
        visibility = GONE
    }

    private fun load(): List<Pair<String, List<WidgetChoice>>> {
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
            .groupBy { it.app }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
            .toList()
    }

    @Composable
    private fun Content() {
        val groups by produceState(emptyList<Pair<String, List<WidgetChoice>>>()) {
            value = withContext(Dispatchers.Default) { load() }
        }
        LazyColumn(
            Modifier
                .fillMaxSize()
                .background(PanelColor)
                .systemBarsPadding()
                .semantics { testTagsAsResourceId = true }
                .testTag("widget_list"),
        ) {
            groups.forEach { (app, widgets) ->
                item {
                    Text(
                        app,
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                }
                items(widgets) { WidgetRow(it) }
            }
        }
    }

    @Composable
    private fun WidgetRow(widget: WidgetChoice) {
        val context = LocalContext.current
        val preview by produceState<ImageBitmap?>(null, widget) {
            value = withContext(Dispatchers.IO) {
                val image = widget.info.loadPreviewImage(context, 0) ?: widget.info.loadIcon(context, 0)
                image?.let {
                    val scale = minOf(1f, MAX_PREVIEW_PX / maxOf(it.intrinsicWidth, it.intrinsicHeight, 1).toFloat())
                    val width = (it.intrinsicWidth * scale).toInt().coerceAtLeast(1)
                    val height = (it.intrinsicHeight * scale).toInt().coerceAtLeast(1)
                    it.toBitmap(width, height).asImageBitmap()
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { onPick(widget.info) }.padding(16.dp, 8.dp),
        ) {
            val size = Modifier.size(112.dp, 72.dp)
            preview?.let { Image(it, null, size, contentScale = ContentScale.Fit) } ?: Spacer(size)
            Column(Modifier.padding(start = 16.dp)) {
                Text(widget.name, color = androidx.compose.ui.graphics.Color.White)
                Text(
                    stringResource(R.string.widget_size, widget.columns, widget.rows),
                    color = androidx.compose.ui.graphics.Color.Gray,
                    fontSize = 13.sp,
                )
            }
        }
    }

    private companion object {
        const val MAX_PREVIEW_PX = 480f
    }
}
