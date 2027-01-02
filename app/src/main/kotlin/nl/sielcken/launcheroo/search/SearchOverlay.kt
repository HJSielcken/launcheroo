package nl.sielcken.launcheroo.search

import android.annotation.SuppressLint
import android.content.Context
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.apps.normalizeForSearch
import nl.sielcken.launcheroo.apps.searchApps
import nl.sielcken.launcheroo.data.LaunchHistory
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.home.HomePager
import nl.sielcken.launcheroo.home.pageAfterSwipe
import nl.sielcken.launcheroo.ui.AccentColor
import nl.sielcken.launcheroo.ui.AppCell
import nl.sielcken.launcheroo.ui.LaunchFromView
import nl.sielcken.launcheroo.ui.LauncherooTheme
import nl.sielcken.launcheroo.ui.Panel
import nl.sielcken.launcheroo.ui.PanelColor
import nl.sielcken.launcheroo.ui.panelChanged

private const val COLUMNS = 5
private const val TAB_APPS = 10

/** App search: a panel at the top of the screen that opens with the keyboard ready. */
@SuppressLint("ViewConstructor")
class SearchOverlay(
    context: Context,
    private val appFlow: StateFlow<List<App>?>,
    private val historyFlow: StateFlow<LaunchHistory>,
    private val layoutFlow: StateFlow<HomeLayout?>,
    private val icons: IconStore,
    private val onLaunch: LaunchFromView,
    private val onPick: (query: String, App) -> Unit,
    private val onLongPress: LaunchFromView,
    /** Null when there is no app store. */
    private val onSearchStore: ((String) -> Unit)?,
    /** How far search is open, from 0 to 1. */
    private val onDim: (Float) -> Unit,
) : FrameLayout(context), Panel {

    private var query by mutableStateOf("")
    private val tabs = PagerState { SearchTab.entries.size }
    private var covering by mutableStateOf(false)
    private var timesOpened by mutableIntStateOf(0)

    override var isOpen = false
        private set

    init {
        visibility = INVISIBLE
        accessibilityPaneTitle = context.getString(R.string.search_apps)
        addView(ComposeView(context).apply { setContent { LauncherooTheme { this@SearchOverlay.Content() } } })
    }

    /** [covering] hides what is behind the search, such as the drawer. */
    fun open(covering: Boolean) {
        if (isOpen) return
        this.covering = covering
        isOpen = true
        query = ""
        tabs.requestScrollToPage(SearchTab.FREQUENT.ordinal)
        timesOpened++
        removeCallbacks(dropFocus)
        animate().cancel()
        visibility = VISIBLE
        panelChanged()
        alpha = 0f
        scaleX = 1f
        scaleY = 1f
        animate().alpha(1f).setDuration(FADE_MS).setUpdateListener { dim() }.withEndAction(null)
    }

    fun close(animate: Boolean = true) {
        if (!isOpen) return
        isOpen = false
        panelChanged()
        windowInsetsController?.hide(WindowInsets.Type.ime())
        animate().cancel()
        if (animate) {
            // Without the field, the keyboard would change its look while it slides away.
            postDelayed(dropFocus, KEYBOARD_MS)
            pivotX = width / 2f
            pivotY = 0f
            // Over the drawer, search fills the screen, and a smaller one would show what is behind its edges.
            val scale = if (covering) 1f else 0.95f
            animate().alpha(0f).scaleX(scale).scaleY(scale).setDuration(CLOSE_MS).withEndAction { visibility = INVISIBLE }
        } else {
            clearFocus()
            visibility = INVISIBLE
            onDim(0f)
        }
    }

    private val dropFocus = Runnable { clearFocus() }

    private fun dim() = onDim(if (covering) 0f else alpha)

    @Composable
    private fun Content() {
        val apps by appFlow.collectAsState()
        val layout by layoutFlow.collectAsState()
        // Ranking uses one moment in time, so icons do not move while the panel is open or an app starts.
        val now = remember(timesOpened) { System.currentTimeMillis() }
        val history = remember(timesOpened) { historyFlow.value }
        val found = remember(apps, history, query, now) {
            val picked = history.picks[normalizeForSearch(query)]
            searchApps(apps.orEmpty(), query, { history.score(it.id, now) }, isPick = { it.id == picked })
        }
        val view = LocalView.current
        val launch: LaunchFromView = { app, from, icon ->
            if (query.isNotBlank()) onPick(normalizeForSearch(query), app)
            onLaunch(app, from, icon)
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(if (covering) PanelColor else Color.Transparent)
                .then(tabSwipes(enabled = query.isBlank()))
                .pointerInput(Unit) { closeOnTap() }
                .statusBarsPadding()
                .imePadding()
                .semantics { testTagsAsResourceId = true },
        ) {
            Column(
                Modifier
                    .padding(8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(PanelColor)
                    .clickable(remember { MutableInteractionSource() }, indication = null) {},
            ) {
                SearchField(onGo = {
                    found.firstOrNull()?.let {
                        launch(it, view, android.graphics.Rect(0, 0, view.width, view.height))
                    }
                })
                // The field is there at once; everything below it rolls out.
                val unrolled = remember { Animatable(0f) }
                LaunchedEffect(timesOpened) {
                    unrolled.snapTo(0f)
                    unrolled.animateTo(1f, tween(UNROLL_MS, easing = EaseOutCubic))
                }
                Column(
                    Modifier.weight(1f, fill = false).clipToBounds().layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, (placeable.height * unrolled.value).roundToInt()) {
                            placeable.place(0, 0)
                        }
                    }.animateContentSize(tween(RESIZE_MS)),
                ) {
                    if (query.isBlank()) {
                        Tabs()
                        // The next tab is made ready after opening, so the first swipe is smooth.
                        val opened by remember { derivedStateOf { unrolled.value == 1f } }
                        HorizontalPager(
                            tabs,
                            Modifier.weight(1f, fill = false),
                            beyondViewportPageCount = if (opened) 1 else 0,
                            userScrollEnabled = false, // Swipes are handled for the whole screen.
                        ) { page ->
                            val shown = remember(apps, history, layout, now, page) {
                                val visible = apps.orEmpty().filterNot { it.edit.hidden }
                                val placed = layout?.placedApps.orEmpty()
                                appsForTab(SearchTab.entries[page], visible, history, now, TAB_APPS, placed)
                            }
                            AppGrid(shown, launch)
                        }
                    } else if (found.isEmpty()) {
                        BasicText(
                            stringResource(R.string.nothing_found),
                            style = TextStyle(color = Color.Gray, fontSize = 16.sp),
                            modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (query.isNotBlank()) AppGrid(found, launch, Modifier.weight(1f, fill = false))
                }
            }
        }
    }

    @Composable
    private fun AppGrid(apps: List<App>, launch: LaunchFromView, modifier: Modifier = Modifier) {
        LazyVerticalGrid(columns = GridCells.Fixed(COLUMNS), modifier = modifier.testTag("search_results")) {
            items(apps, key = { it.id }) { app ->
                AppCell(app, icons, launch, onLongPress, Modifier.height(99.dp), labelLines = 2)
            }
        }
    }

    /** The tabs follow a finger anywhere on the screen, and settle like the home pages. */
    @Composable
    private fun tabSwipes(enabled: Boolean): Modifier {
        val flingVelocity = with(LocalDensity.current) { HomePager.FLING_DP_PER_SECOND.dp.toPx() }
        var startPage by remember { mutableIntStateOf(0) }
        return Modifier.pointerInput(Unit) { ignoreTapsWhileSliding() }.draggable(
            state = rememberDraggableState { tabs.dispatchRawDelta(-it) },
            orientation = Orientation.Horizontal,
            enabled = enabled,
            onDragStarted = {
                startPage = tabs.targetPage
                tabs.stopScroll()
            },
            onDragStopped = { velocity ->
                val width = tabs.layoutInfo.pageSize
                val scrolled = (tabs.position * width).roundToInt()
                settleOn(pageAfterSwipe(scrolled, width, startPage, velocity, flingVelocity, tabs.pageCount))
            },
        )
    }

    /** Touching a tab that still slides is meant for the tab, not for the app that happens to pass by. */
    private suspend fun PointerInputScope.ignoreTapsWhileSliding() = awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // The very end of a slide is too slow to see, and should not swallow a tap.
        if (tabs.isScrollInProgress && abs(tabs.currentPageOffsetFraction) > 0.02f) down.consume()
    }

    /** Unlike a click, this does not count a finger that moved. */
    private suspend fun PointerInputScope.closeOnTap() = awaitEachGesture {
        val down = awaitFirstDown()
        while (true) {
            val finger = awaitPointerEvent().changes.find { it.id == down.id } ?: break
            if (finger.isConsumed || (finger.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            if (finger.changedToUp()) {
                finger.consume()
                close()
                break
            }
        }
    }

    private suspend fun settleOn(page: Int) =
        tabs.animateScrollToPage(page, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))

    /** 0 is the first tab, and 0.5 is halfway to the second. */
    private val PagerState.position get() = currentPage + currentPageOffsetFraction

    @Composable
    private fun SearchField(onGo: () -> Unit) {
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(timesOpened) {
            if (timesOpened > 0) {
                focus.requestFocus()
                keyboard?.show()
            }
        }
        val hint = stringResource(R.string.search_apps)
        Row(Modifier.fillMaxWidth().height(49.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_search), null, Modifier.padding(horizontal = 18.dp).size(24.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = SolidColor(AccentColor),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { onGo() }),
                decorationBox = { field ->
                    if (query.isEmpty()) BasicText(hint, style = TextStyle(color = Color.Gray, fontSize = 16.sp))
                    field()
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    .semantics { contentDescription = hint }
                    .testTag("search_field"),
            )
            if (onSearchStore != null) {
                Image(
                    painterResource(R.drawable.ic_store),
                    stringResource(R.string.search_play_store),
                    Modifier.clickable { onSearchStore(query) }.padding(12.dp).size(24.dp),
                )
            }
        }
    }

    @Composable
    private fun Tabs() {
        val scope = rememberCoroutineScope()
        Row(
            Modifier.fillMaxWidth().drawBehind {
                val line = Size(size.width / tabs.pageCount, 3.dp.toPx())
                drawRect(AccentColor, Offset(tabs.position * line.width, size.height - line.height), line)
            },
        ) {
            SearchTab.entries.forEachIndexed { index, entry ->
                val name = when (entry) {
                    SearchTab.FREQUENT -> R.string.tab_frequent
                    SearchTab.RECENT -> R.string.tab_recent
                    SearchTab.NEW -> R.string.tab_new
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f).selectable(tabs.targetPage == index, role = Role.Tab) {
                        scope.launch { settleOn(index) }
                    }.padding(bottom = 3.dp),
                ) {
                    Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                        BasicText(
                            stringResource(name).uppercase(),
                            style = TextStyle(fontSize = 13.sp),
                            color = { lerp(Color.White, Color.Gray, abs(tabs.position - index).coerceAtMost(1f)) },
                            maxLines = 1,
                            autoSize = TextAutoSize.StepBased(6.sp, 13.sp),
                        )
                    }
                }
            }
        }
    }

    private companion object {
        // Measured in Nova Launcher.
        const val FADE_MS = 85L

        // Nova waits before the apps come, and closes in one blink.
        const val UNROLL_MS = 200
        const val CLOSE_MS = 120L

        /** At least as long as the keyboard takes to slide away. */
        const val KEYBOARD_MS = 400L
        const val RESIZE_MS = 150
    }
}
