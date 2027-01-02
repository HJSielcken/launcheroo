package nl.sielcken.launcheroo.drawer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.data.LaunchHistory
import nl.sielcken.launcheroo.home.FolderItem
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.search.SearchTab
import nl.sielcken.launcheroo.search.appsForTab
import nl.sielcken.launcheroo.ui.AccentColor
import nl.sielcken.launcheroo.ui.AppCell
import nl.sielcken.launcheroo.ui.LaunchFromView
import kotlin.math.roundToInt

@Composable
fun DrawerContent(
    appFlow: StateFlow<List<App>?>,
    historyFlow: StateFlow<LaunchHistory>,
    layoutFlow: StateFlow<HomeLayout?>,
    icons: IconStore,
    columns: Int,
    onLaunch: LaunchFromView,
    onLongPress: (App) -> Unit,
    onOpenFolder: (Long, android.graphics.Rect) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    pullToClose: NestedScrollConnection,
) {
    val apps = appFlow.collectAsState().value.orEmpty()
    val history by historyFlow.collectAsState()
    val layout by layoutFlow.collectAsState()
    val folders = remember(apps, layout) {
        val byId = apps.associateBy { it.id }
        layout?.drawerFolders.orEmpty().map { placed ->
            val folder = placed.item as FolderItem
            DrawerFolder(placed.id, folder.name, folder.appIds.mapNotNull(byId::get))
        }
    }
    // Apps in a folder are not repeated in the list.
    val listed = remember(apps, folders) {
        val inFolders = folders.flatMapTo(HashSet()) { folder -> folder.apps.map { it.id } }
        apps.filter { it.id !in inFolders && !it.edit.hidden }
    }
    val suggested = remember(apps, history, columns) {
        appsForTab(SearchTab.FREQUENT, apps.filterNot { it.edit.hidden }, history, System.currentTimeMillis(), columns)
            .filter { it.id in history.records }
    }
    val gridState = rememberLazyGridState()

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .nestedScroll(pullToClose)
            .semantics { testTagsAsResourceId = true },
    ) {
        SearchButton(onSearch, onSettings)
        Box(Modifier.weight(1f)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxSize().testTag("drawer_apps"),
            ) {
                if (suggested.isNotEmpty()) {
                    items(suggested, key = { "suggested ${it.id}" }) { app ->
                        AppCell(app, icons, onLaunch, onLongPress, Modifier.height(CELL_HEIGHT))
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(1.dp)
                            .background(Color(0xFF2E2E2E)))
                    }
                }
                items(folders, key = { "folder ${it.id}" }) { folder ->
                    FolderCell(
                        folder.name, folder.apps, icons, { onOpenFolder(folder.id, it) }, Modifier.height(CELL_HEIGHT),
                    )
                }
                items(listed, key = { it.id }) { app ->
                    AppCell(app, icons, onLaunch, onLongPress, Modifier.height(CELL_HEIGHT))
                }
            }
            val headerItems = folders.size + if (suggested.isEmpty()) 0 else suggested.size + 1
            FastScroller(gridState, listed, headerItems, Modifier.align(Alignment.CenterEnd))
        }
    }
}

private class DrawerFolder(val id: Long, val name: String, val apps: List<App>)

private val CELL_HEIGHT = 100.dp

@Composable
private fun SearchButton(onSearch: () -> Unit, onSettings: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(8.dp)
            .fillMaxWidth()
            .height(48.dp)
            .background(Color(0xFF2E2E2E), RoundedCornerShape(22.dp))
            .clickable(onClick = onSearch)
            .testTag("drawer_search"),
    ) {
        Image(painterResource(R.drawable.ic_search), null, Modifier.padding(horizontal = 16.dp).size(24.dp))
        BasicText(
            stringResource(R.string.search_apps),
            style = TextStyle(color = Color.Gray, fontSize = 16.sp),
            modifier = Modifier.weight(1f),
        )
        Image(
            painterResource(R.drawable.ic_settings),
            stringResource(R.string.settings),
            Modifier.clickable(onClick = onSettings).padding(12.dp).size(24.dp),
        )
    }
}

/** A bar at the right edge: drag it to jump through the alphabet. */
@Composable
private fun FastScroller(state: LazyGridState, apps: List<App>, headerItems: Int, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val fraction by remember {
        derivedStateOf {
            val info = state.layoutInfo
            val hidden = info.totalItemsCount - info.visibleItemsInfo.size
            dragFraction ?: if (hidden <= 0) 0f else (state.firstVisibleItemIndex.toFloat() / hidden).coerceIn(0f, 1f)
        }
    }
    val visible = state.isScrollInProgress || dragFraction != null
    val currentApps by rememberUpdatedState(apps)
    val currentHeader by rememberUpdatedState(headerItems)

    Box(
        modifier
            .fillMaxHeight()
            .width(20.dp)
            .pointerInput(Unit) {
                fun jump(y: Float) {
                    if (currentApps.isEmpty()) return
                    val target = (y / size.height).coerceIn(0f, 1f)
                    dragFraction = target
                    scope.launch { state.scrollToItem(currentHeader + (target * currentApps.lastIndex).roundToInt()) }
                }
                detectVerticalDragGestures(
                    onDragStart = { jump(it.y) },
                    onDragEnd = { dragFraction = null },
                    onDragCancel = { dragFraction = null },
                ) { change, _ -> jump(change.position.y) }
            },
    ) {
        if (visible) {
            Box(Modifier.fillMaxHeight().padding(vertical = 24.dp)) {
                Box(Modifier.fillMaxSize()) {
                    Thumb(fraction)
                }
            }
        }
    }
    val dragged = dragFraction
    if (dragged != null && apps.isNotEmpty()) {
        val letter = apps[(dragged * apps.lastIndex).roundToInt()].label.take(1).uppercase()
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.padding(end = 40.dp).size(56.dp).background(AccentColor, CircleShape),
        ) {
            BasicText(letter, style = TextStyle(color = Color.White, fontSize = 28.sp))
        }
    }
}

@Composable
private fun Thumb(fraction: Float) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val travel = constraints.maxHeight
        Box(
            Modifier
                .offset { IntOffset(0, (fraction * (travel - 48.dp.toPx())).roundToInt()) }
                .padding(start = 12.dp)
                .width(4.dp)
                .height(48.dp)
                .background(AccentColor, CircleShape),
        )
    }
}
