package nl.sielcken.launcheroo.overview

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.ui.PanelColor
import nl.sielcken.launcheroo.ui.SearchField
import nl.sielcken.launcheroo.widget.WidgetList

/** The height of the buttons, which move along on top of the sheet. */
internal const val BUTTONS_DP = 96

@Composable
internal fun OverviewSheet(
    timesOpened: Int,
    query: String,
    onQuery: (String) -> Unit,
    cellsOf: (AppWidgetProviderInfo) -> Pair<Int, Int>,
    /** How far the sheet is up, from 0 to 1. */
    raised: () -> Float,
    scroll: NestedScrollConnection,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onSearching: () -> Unit,
    onWidget: (AppWidgetProviderInfo) -> Unit,
    onWallpaper: () -> Unit,
    onSettings: () -> Unit,
) {
    val dragged = Modifier.draggable(rememberDraggableState(onDrag), Orientation.Vertical, onDragStopped = { onDragEnd(it) })
    Column(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
        Row(
            dragged.fillMaxWidth().height(BUTTONS_DP.dp).graphicsLayer { alpha = (1 - raised() * 3).coerceAtLeast(0f) },
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            OverviewButton(R.drawable.ic_wallpaper, R.string.wallpaper, onWallpaper)
            OverviewButton(R.drawable.ic_settings, R.string.settings, onSettings)
        }
        Column(
            Modifier.fillMaxSize().background(PanelColor, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
        ) {
            Column(dragged.fillMaxWidth().padding(16.dp, 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.padding(bottom = 12.dp).size(32.dp, 4.dp).background(Color.Gray, CircleShape))
                SearchField(
                    query, onQuery, stringResource(R.string.search_widgets), "widget_search",
                    onFocused = { if (it) onSearching() },
                )
            }
            WidgetList(timesOpened, query, cellsOf, onWidget, Modifier.nestedScroll(scroll))
        }
    }
}

@Composable
private fun OverviewButton(icon: Int, title: Int, onClick: () -> Unit) = Column(
    Modifier
        .fillMaxHeight()
        .clip(RoundedCornerShape(24.dp))
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 24.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Image(painterResource(icon), null, Modifier.size(32.dp))
    Text(stringResource(title), color = Color.White, fontSize = 14.sp)
}
