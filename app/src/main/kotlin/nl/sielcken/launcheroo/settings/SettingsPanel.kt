package nl.sielcken.launcheroo.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.installedIconPacks
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.ui.AccentColor
import nl.sielcken.launcheroo.ui.PanelColor

/** Bringing over a Nova Launcher backup. */
class SettingsImport(val canUndo: Flow<Boolean>, val onImport: () -> Unit, val onUndo: () -> Unit)

/** The number of home pages is part of the layout, not of the settings. */
class SettingsPages(val layout: Flow<HomeLayout>, val onAdd: () -> Unit, val onRemove: () -> Unit)

/** One row. [related] are words that also find it. */
private class Setting(val group: Int, val name: Int, val related: Int, val row: @Composable () -> Unit)

private val ValueColor = Color(0xFFB0B0B0)

@Composable
fun SettingsPanel(
    settingsFlow: StateFlow<Settings>,
    appFlow: StateFlow<List<App>?>,
    pages: SettingsPages,
    novaImport: SettingsImport,
    query: String,
    onQuery: (String) -> Unit,
    onSearching: (Boolean) -> Unit,
    onChange: ((Settings) -> Settings) -> Unit,
    onDone: () -> Unit,
) {
    val settings by settingsFlow.collectAsState()
    val apps = appFlow.collectAsState().value.orEmpty()
    val layout by pages.layout.collectAsState(HomeLayout())
    val canUndo by novaImport.canUndo.collectAsState(false)

    val all = listOfNotNull(
        Setting(R.string.home_screen, R.string.columns, R.string.find_columns) {
            Stepper(R.string.columns, settings.columns, Settings.COLUMNS) { n -> onChange { it.copy(columns = n) } }
        },
        Setting(R.string.home_screen, R.string.rows, R.string.find_rows) {
            Stepper(R.string.rows, settings.rows, Settings.ROWS) { n -> onChange { it.copy(rows = n) } }
        },
        Setting(R.string.home_screen, R.string.pages, R.string.find_pages) {
            // Pages with something on them cannot be removed.
            val fewest = if (layout.canRemovePage) 1 else layout.pages
            Stepper(R.string.pages, layout.pages, fewest..maxOf(fewest, Settings.MAX_PAGES)) { n ->
                if (n > layout.pages) pages.onAdd() else pages.onRemove()
            }
        },
        Setting(R.string.home_screen, R.string.app_names, R.string.find_app_names) {
            Toggle(R.string.app_names, settings.homeLabels) { on -> onChange { it.copy(homeLabels = on) } }
        },
        Setting(R.string.icons, R.string.icon_pack, R.string.find_icon_pack) {
            IconPackRow(settings.iconPack) { pack -> onChange { it.copy(iconPack = pack) } }
        },
        Setting(R.string.icons, R.string.icon_size, R.string.find_icon_size) {
            IconSizeRow(settings.iconPercent) { percent -> onChange { it.copy(iconPercent = percent) } }
        },
        Setting(R.string.dock_and_drawer, R.string.dock_icons, R.string.find_dock_icons) {
            Stepper(R.string.dock_icons, settings.dockIcons, Settings.DOCK_ICONS) { n ->
                onChange { it.copy(dockIcons = n) }
            }
        },
        Setting(R.string.dock_and_drawer, R.string.drawer_columns, R.string.find_drawer_columns) {
            Stepper(R.string.drawer_columns, settings.drawerColumns, Settings.DRAWER_COLUMNS) { n ->
                onChange { it.copy(drawerColumns = n) }
            }
        },
        Setting(R.string.dock_and_drawer, R.string.hidden_apps, R.string.find_hidden_apps) {
            HiddenAppsRow(apps) { id, hide -> onChange { now -> now.edit(id) { it.copy(hidden = hide) } } }
        },
        Setting(R.string.gestures, R.string.swipe_up, R.string.find_swipe_up) {
            SwipeRow(R.string.swipe_up, settings.swipeUp, apps) { swipe -> onChange { it.copy(swipeUp = swipe) } }
        },
        Setting(R.string.gestures, R.string.swipe_down, R.string.find_swipe_down) {
            SwipeRow(R.string.swipe_down, settings.swipeDown, apps) { swipe -> onChange { it.copy(swipeDown = swipe) } }
        },
        Setting(R.string.gestures, R.string.dock_swipe_up, R.string.find_dock_swipe_up) {
            SwipeRow(R.string.dock_swipe_up, settings.dockSwipeUp, apps) { swipe ->
                onChange { it.copy(dockSwipeUp = swipe) }
            }
        },
        Setting(R.string.nova_launcher, R.string.import_nova, R.string.find_import) {
            SettingRow(stringResource(R.string.import_nova), Modifier.clickable(onClick = novaImport.onImport))
        },
        if (canUndo) {
            Setting(R.string.nova_launcher, R.string.undo_import, R.string.find_undo) {
                SettingRow(stringResource(R.string.undo_import), Modifier.clickable(onClick = novaImport.onUndo))
            }
        } else null,
    )
    val resources = LocalResources.current
    val found = fuzzySearch(all, query, { resources.getString(it.name) }, { resources.getString(it.related) })

    Column(
        Modifier
            .fillMaxSize()
            .background(PanelColor, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .navigationBarsPadding()
            .imePadding()
            .semantics { testTagsAsResourceId = true },
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(query, onQuery, onSearching, Modifier.weight(1f))
            TextButton(onDone) { Text(stringResource(R.string.done)) }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).testTag("settings_list")) {
            found.forEachIndexed { index, setting ->
                // Results are in order of relevance, so groups only make sense in the full list.
                if (query.isBlank() && setting.group != found.getOrNull(index - 1)?.group) Header(setting.group)
                key(setting.name) { setting.row() }
            }
            if (found.isEmpty()) {
                Text(stringResource(R.string.nothing_found), Modifier.padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite }, ValueColor)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, onSearching: (Boolean) -> Unit, modifier: Modifier) {
    val hint = stringResource(R.string.search_settings)
    var focused by remember { mutableStateOf(false) }
    val keyboard = WindowInsets.isImeVisible
    var keyboardSeen by remember(focused) { mutableStateOf(false) }
    // The live preview comes back once the keyboard closes.
    LaunchedEffect(focused, keyboard) {
        if (keyboard) keyboardSeen = true
        onSearching(focused && (keyboard || !keyboardSeen))
    }
    Row(
        modifier.height(48.dp).background(Color(0xFF2E2E2E), RoundedCornerShape(22.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_search), null, Modifier.padding(horizontal = 14.dp).size(22.dp))
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
            cursorBrush = SolidColor(AccentColor),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            decorationBox = { field ->
                if (query.isEmpty()) Text(hint, color = Color.Gray, fontSize = 16.sp)
                field()
            },
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = hint }
                .testTag("settings_search"),
        )
        if (query.isNotEmpty()) {
            val clear = stringResource(R.string.clear)
            Text(
                "✕",
                Modifier.clickable { onQuery("") }.padding(12.dp).semantics { contentDescription = clear },
                Color.White,
                fontSize = with(LocalDensity.current) { 16.dp.toSp() }, // Fits the field at any text size.
                lineHeight = with(LocalDensity.current) { 24.dp.toSp() },
            )
        }
    }
}

@Composable
private fun Header(title: Int) = Text(
    stringResource(title),
    Modifier.padding(start = 24.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
    ValueColor,
    fontSize = 14.sp,
    fontWeight = FontWeight.Medium,
)

@Composable
private fun SettingRow(title: String, modifier: Modifier = Modifier, value: String? = null, end: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White)
            if (value != null) Text(value, color = ValueColor, fontSize = 13.sp)
        }
        end()
    }
}

@Composable
private fun Stepper(title: Int, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    val name = stringResource(title)
    // Only changes are spoken, not the values that are there when settings opens.
    var touched by remember { mutableStateOf(false) }
    fun change(to: Int) {
        touched = true
        onChange(to)
    }
    SettingRow(name) {
        val fewer = stringResource(R.string.fewer, name)
        val more = stringResource(R.string.more, name)
        TextButton({ change(value - 1) }, Modifier.semantics { contentDescription = fewer }, value > range.first) {
            Text("−", fontSize = 22.sp)
        }
        Text("$value", Modifier.widthIn(min = 28.dp).semantics { if (touched) liveRegion = LiveRegionMode.Polite }, Color.White, textAlign = TextAlign.Center)
        TextButton({ change(value + 1) }, Modifier.semantics { contentDescription = more }, value < range.last) {
            Text("+", fontSize = 22.sp)
        }
    }
}

@Composable
private fun Toggle(title: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    var touched by remember { mutableStateOf(false) }
    val row = Modifier
        .toggleable(checked, role = Role.Switch) {
            touched = true
            onChange(it)
        }
        .semantics { if (touched) liveRegion = LiveRegionMode.Polite }
    SettingRow(stringResource(title), row) { Switch(checked, onCheckedChange = null) }
}

@Composable
private fun IconSizeRow(percent: Int, onChange: (Int) -> Unit) {
    // Icons are only drawn again when the finger lets go.
    var dragged by remember(percent) { mutableIntStateOf(percent) }
    SettingRow(stringResource(R.string.icon_size), value = "$dragged%") {
        val name = stringResource(R.string.icon_size)
        Slider(
            value = dragged.toFloat(),
            onValueChange = { dragged = (it / 5).roundToInt() * 5 },
            onValueChangeFinished = { onChange(dragged) },
            valueRange = Settings.ICON_PERCENT.run { first.toFloat()..last.toFloat() },
            modifier = Modifier.widthIn(max = 200.dp).clearAndSetSemantics {
                contentDescription = name
                stateDescription = "$dragged%"
                val range = Settings.ICON_PERCENT
                progressBarRangeInfo = ProgressBarRangeInfo(dragged.toFloat(), range.first.toFloat()..range.last.toFloat())
                setProgress { wanted ->
                    val rounded = ((wanted / 5).roundToInt() * 5).coerceIn(range)
                    (rounded != dragged).also {
                        dragged = rounded
                        onChange(rounded)
                    }
                }
            },
        )
    }
}

@Composable
private fun IconPackRow(selected: String?, onPick: (String?) -> Unit) {
    val context = LocalContext.current
    val packs by produceState(emptyList<Pair<String, String>>()) {
        value = withContext(Dispatchers.IO) { installedIconPacks(context.packageManager) }
    }
    var open by remember { mutableStateOf(false) }
    val none = stringResource(R.string.own_icons)
    SettingRow(
        stringResource(R.string.icon_pack),
        Modifier.clickable { open = true },
        value = packs.find { it.first == selected }?.second ?: none,
    )
    if (open) {
        val choices = listOf(null to none) + packs
        ChoiceDialog(R.string.icon_pack, choices.map { it.second }, choices.indexOfFirst { it.first == selected }, { open = false }) { onPick(choices[it].first) }
    }
}

@Composable
private fun HiddenAppsRow(apps: List<App>, onChange: (String, Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SettingRow(
        stringResource(R.string.hidden_apps),
        Modifier.clickable { open = true },
        value = "${apps.count { it.edit.hidden }}",
    )
    if (!open) return
    // Hidden ones first, and rows stay where they are while the list is open.
    val order = remember { apps.sortedBy { !it.edit.hidden }.map { it.id } }
    val byId = apps.associateBy { it.id }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.hidden_apps)) },
        text = {
            LazyColumn {
                items(order.mapNotNull(byId::get), key = { it.id }) { app ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(app.edit.hidden, role = Role.Checkbox) { onChange(app.id, it) },
                    ) {
                        Checkbox(app.edit.hidden, onCheckedChange = null)
                        Text(app.label, Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text(stringResource(R.string.done)) } },
    )
}

@Composable
private fun SwipeRow(title: Int, swipe: Swipe, apps: List<App>, onPick: (Swipe) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    var choosingApp by remember { mutableStateOf(false) }
    val names = SwipeAction.entries.map { stringResource(it.title) }
    SettingRow(
        stringResource(title),
        Modifier.clickable { choosing = true },
        value = apps.takeIf { swipe.action == SwipeAction.APP }?.find { it.id == swipe.appId }?.label
            ?: names[swipe.action.ordinal],
    )
    if (choosing) {
        ChoiceDialog(title, names, swipe.action.ordinal, { choosing = false }) {
            val action = SwipeAction.entries[it]
            if (action == SwipeAction.APP) choosingApp = true else onPick(Swipe(action))
        }
    }
    if (choosingApp) {
        ChoiceDialog(title, apps.map { it.label }, apps.indexOfFirst { it.id == swipe.appId }, { choosingApp = false }) {
            onPick(Swipe(SwipeAction.APP, apps[it].id))
        }
    }
}

private val SwipeAction.title
    get() = when (this) {
        SwipeAction.NONE -> R.string.action_none
        SwipeAction.SEARCH -> R.string.action_search
        SwipeAction.DRAWER -> R.string.action_drawer
        SwipeAction.NOTIFICATIONS -> R.string.action_notifications
        SwipeAction.APP -> R.string.action_app
    }

@Composable
private fun ChoiceDialog(
    title: Int,
    choices: List<String>,
    selected: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(title)) },
    text = {
        LazyColumn {
            items(choices.size) { index ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(index == selected, role = Role.RadioButton) {
                            onDismiss()
                            onPick(index)
                        },
                ) {
                    RadioButton(index == selected, onClick = null)
                    Text(choices[index], Modifier.padding(start = 12.dp))
                }
            }
        }
    },
    confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)
