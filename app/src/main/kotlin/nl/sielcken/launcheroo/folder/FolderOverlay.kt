package nl.sielcken.launcheroo.folder

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.home.FolderItem
import nl.sielcken.launcheroo.ui.AppCell
import nl.sielcken.launcheroo.ui.LaunchFromView
import nl.sielcken.launcheroo.ui.Panel
import nl.sielcken.launcheroo.ui.LauncherooTheme
import nl.sielcken.launcheroo.ui.RaisedColor
import nl.sielcken.launcheroo.ui.panelChanged

/** An open folder: a small window that grows out of its icon. */
@SuppressLint("ViewConstructor")
class FolderOverlay(
    context: Context,
    private val icons: IconStore,
    private val onLaunch: LaunchFromView,
    private val onLongPress: (folderId: Long, App, View, Rect) -> Unit,
    private val onEdited: (folderId: Long, FolderItem) -> Unit,
    /** How far the folder is open, from 0 to 1. */
    private val onDim: (Float) -> Unit,
) : FrameLayout(context), Panel {

    private var folder by mutableStateOf<FolderItem?>(null)
    private var window by mutableStateOf<FolderWindow?>(null)
    private var editing by mutableStateOf(false)
    private var dragged by mutableStateOf<String?>(null)
    private var scroll by mutableStateOf(LazyGridState())

    var apps by mutableStateOf<List<App>>(emptyList())
        private set
    var folderId = 0L
        private set
    override var isOpen = false
        private set

    private val compose = ComposeView(context).apply { setContent { LauncherooTheme { this@FolderOverlay.Content() } } }

    init {
        visibility = INVISIBLE
        addView(compose)
    }

    /** Opens at [icon], staying inside [area]. Both are in this view's coordinates. */
    fun open(id: Long, item: FolderItem, folderApps: List<App>, icon: Rect, area: Rect, overDrawer: Boolean = false) {
        this.overDrawer = overDrawer
        folderId = id
        folder = item
        apps = folderApps
        dragged = null
        editing = false
        isOpen = true
        // A new list, so the apps of the last folder do not move away in this one.
        scroll = LazyGridState()

        val columns = folderColumns(folderApps.size)
        val rows = ((folderApps.size + columns - 1) / columns).coerceAtMost(FOLDER_VISIBLE_ROWS)
        val cellWidth = dp(CELL_WIDTH).coerceAtMost((area.width() - 2 * dp(MARGIN)) / columns)
        val height = rows * dp(CELL_HEIGHT) + dp(PADDING) + dp(TITLE_HEIGHT)
        val inner = Rect(area).apply { inset(dp(MARGIN), 0) }
        val bounds = placeNear(icon.centerX(), icon.centerY(), cellWidth * columns, height, inner)
        window = FolderWindow(bounds, columns, cellWidth, dp(CELL_HEIGHT), dp(PADDING))

        compose.animate().cancel()
        compose.pivotX = icon.exactCenterX()
        compose.pivotY = icon.exactCenterY()
        compose.scaleX = 0.3f
        compose.scaleY = 0.3f
        compose.alpha = 0f
        accessibilityPaneTitle = item.name
        visibility = VISIBLE
        panelChanged()
        compose.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(OPEN_MS)
            .setInterpolator(GROW).setUpdateListener { dim(compose.alpha) }.withEndAction(null)
    }

    /** The drawer covers what normally gets darker behind a folder. */
    private var overDrawer = false

    private fun dim(amount: Float) {
        setBackgroundColor(Color.Black.copy(alpha = if (overDrawer) DRAWER_DIM * amount else 0f).toArgb())
        onDim(if (overDrawer) 0f else amount)
    }

    fun close(animate: Boolean = true) {
        if (!isOpen) return
        isOpen = false
        panelChanged()
        editing = false
        compose.animate().cancel()
        if (animate) {
            compose.animate().scaleX(0.3f).scaleY(0.3f).alpha(0f).setDuration(CLOSE_MS).setInterpolator(GROW)
                .withEndAction { visibility = INVISIBLE }
        } else {
            visibility = INVISIBLE
            dim(0f)
        }
    }

    fun edit() {
        editing = true
    }

    private val scrolled get() =
        window?.let { scroll.firstVisibleItemIndex / it.columns * it.cellHeight + scroll.firstVisibleItemScrollOffset } ?: 0

    /** Where the icon of [app] is. */
    fun placeOf(app: App): RectF? {
        val window = window ?: return null
        val index = apps.indexOfFirst { it.id == app.id }.takeIf { it >= 0 } ?: return null
        val size = icons.style.sizePx
        val left = window.bounds.left + index % window.columns * window.cellWidth + (window.cellWidth - size) / 2f
        val top = window.bounds.top + window.padding + index / window.columns * window.cellHeight - scrolled + dp(ICON_TOP)
        return RectF(left, top.toFloat(), left + size, top.toFloat() + size)
    }

    /** Moves [app] to the place under the finger. Returns false when the finger left the window. */
    fun reorder(app: App, x: Float, y: Float): Boolean {
        val index = window?.indexAt(x, y, scrolled, apps.size) ?: return false
        dragged = app.id
        if (apps.getOrNull(index)?.id != app.id) {
            apps = apps.filter { it.id != app.id }.toMutableList().apply { add(index.coerceAtMost(size), app) }
        }
        return true
    }

    fun endReorder() {
        dragged = null
        val item = folder ?: return
        val order = apps.map { it.id }
        if (order == item.appIds) return
        folder = item.copy(appIds = order).also { onEdited(folderId, it) }
    }

    @Composable
    private fun Content() {
        val folder = folder ?: return
        val window = window ?: return
        val density = LocalDensity.current
        Box(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null) { close() }
                .semantics { testTagsAsResourceId = true },
        ) {
            val size = with(density) {
                Modifier.size(window.bounds.width().toDp(), window.bounds.height().toDp())
            }
            Column(
                Modifier
                    .offset { IntOffset(window.bounds.left, window.bounds.top) }
                    .then(size)
                    .background(RaisedColor, RoundedCornerShape(24.dp))
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .padding(top = PADDING.dp)
                    .testTag("folder"),
            ) {
                key(scroll) {
                    LazyVerticalGrid(GridCells.Fixed(window.columns), state = scroll, modifier = Modifier.weight(1f)) {
                        items(apps, key = { it.id }) { app ->
                            AppCell(
                                app, icons, onLaunch,
                                onLongPress = { pressed, view, icon -> onLongPress(folderId, pressed, view, icon) },
                                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).height(CELL_HEIGHT.dp)
                                    .alpha(if (app.id == dragged) 0f else 1f),
                            )
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(TITLE_HEIGHT.dp), contentAlignment = Alignment.Center) {
                    BasicText(
                        folder.name,
                        style = TextStyle(color = Color.White, fontSize = with(density) { minOf(15.sp.toPx(), 20.dp.toPx()).toSp() }, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { editing = true }.padding(horizontal = 40.dp, vertical = 8.dp),
                    )
                    Image(
                        painterResource(R.drawable.ic_more),
                        stringResource(R.string.folder_options),
                        Modifier.align(Alignment.CenterEnd).clickable { editing = true }.padding(8.dp).size(24.dp),
                    )
                }
            }
        }
        if (editing) {
            EditFolderDialog(
                folder,
                onDismiss = { editing = false },
                onDone = {
                    editing = false
                    this@FolderOverlay.folder = it
                    onEdited(folderId, it)
                },
            )
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val CELL_WIDTH = 86
        const val CELL_HEIGHT = 94
        const val PADDING = 6
        const val TITLE_HEIGHT = 40
        const val MARGIN = 8
        const val ICON_TOP = 4
        const val DRAWER_DIM = 0.5f
        const val OPEN_MS = 280L
        const val CLOSE_MS = 200L
        val GROW = PathInterpolator(0.2f, 0.6f, 0.1f, 1f)
    }
}
