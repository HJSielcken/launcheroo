package nl.sielcken.launcheroo.nova

import nl.sielcken.launcheroo.apps.ICON_FILE
import nl.sielcken.launcheroo.home.AppItem
import nl.sielcken.launcheroo.home.CellArea
import nl.sielcken.launcheroo.home.DOCK
import nl.sielcken.launcheroo.home.DRAWER
import nl.sielcken.launcheroo.home.FolderItem
import nl.sielcken.launcheroo.home.GridSize
import nl.sielcken.launcheroo.home.HomeGrids
import nl.sielcken.launcheroo.home.HomeItem
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.home.UNITS_PER_CELL
import nl.sielcken.launcheroo.home.WidgetItem
import nl.sielcken.launcheroo.settings.Settings
import nl.sielcken.launcheroo.settings.Swipe
import nl.sielcken.launcheroo.settings.SwipeAction
import kotlin.math.roundToInt

/** What an import will put on the phone, and what it has to leave out. */
class NovaImport(
    val settings: Settings,
    val layout: HomeLayout,
    /** Names of apps that are not installed here. */
    val missingApps: List<String>,
    val skippedShortcuts: Int,
    /** Images that the settings refer to, by file name. */
    val iconFiles: Map<String, ByteArray> = emptyMap(),
)

/** [installed] has the app ids on this phone, as "package/class#user". */
fun importNova(backup: NovaBackup, installed: Collection<String>, mainUser: Long, current: Settings): NovaImport =
    NovaImporter(backup, installed, mainUser, current).run()

private class NovaImporter(
    private val backup: NovaBackup,
    private val installed: Collection<String>,
    private val mainUser: Long,
    private val current: Settings,
) {
    private val known = installed.toSet()
    private val missing = LinkedHashSet<String>()
    private var skipped = 0
    private val iconFiles = HashMap<String, ByteArray>()

    fun run(): NovaImport {
        val settings = withEdits(settings())
        val grids = HomeGrids(GridSize(settings.columns, settings.rows), GridSize(settings.dockIcons, 1))
        val places = backup.items.filter { it.container == NovaItem.DESKTOP || it.container == NovaItem.DOCK_CONTAINER }
        val pages = number("workspace_screen_count", 1..Settings.MAX_PAGES) ?: 1

        var layout = HomeLayout(pages = pages, ready = true)
        for (place in places.sortedWith(compareBy({ it.screen }, { it.cellY }, { it.cellX }))) {
            val item = convert(place) ?: continue
            layout = if (place.container == NovaItem.DOCK_CONTAINER) {
                layout.add(item, DOCK, CellArea(units(place.cellX), 0))
            } else {
                val area = CellArea(units(place.cellX), units(place.cellY), units(place.spanX), units(place.spanY))
                layout.add(item, place.screen, area)
            }
        }
        for (folder in backup.drawerFolders) {
            val apps = appsIn(NovaItem.DRAWER_FOLDERS - folder.id)
            if (apps.isNotEmpty()) layout = layout.add(FolderItem(folder.title, apps), DRAWER, CellArea(0, 0))
        }
        return NovaImport(settings, layout.withPages(pages).fit(grids), missing.toList(), skipped, iconFiles)
    }

    private fun convert(place: NovaItem): HomeItem? = when (place.type) {
        NovaItem.APP -> appId(place)?.let(::AppItem)
        NovaItem.WIDGET -> place.widget?.let(::fullComponent)?.let { WidgetItem(it) }
        NovaItem.FOLDER -> appsIn(place.id).let { apps ->
            when (apps.size) {
                0 -> null
                1 -> AppItem(apps.single())
                else -> FolderItem(
                    name = place.title,
                    appIds = apps,
                    tapOpensFirst = launcherAction(place.swipeUpIntent) == "FIRST_ITEM_IN_FOLDER",
                )
            }
        }
        else -> null.also { skipped++ }
    }

    private fun appsIn(container: Long): List<String> = backup.items
        .filter { it.container == container && it.type == NovaItem.APP }
        .sortedWith(compareBy({ it.screen }, { it.cellY }, { it.cellX }, { it.rank }))
        .mapNotNull(::appId)
        .distinct()

    /** The same app on this phone. Some apps rename their start screen, so the package is enough. */
    private fun appId(item: NovaItem): String? {
        val component = componentOf(item.intent)
        val found = component?.let {
            val app = NovaApp(component, item.profile)
            exactId(app) ?: installed.find { id ->
                id.startsWith(component.substringBefore('/') + "/") && id.endsWith("#${user(app)}")
            }
        }
        if (found == null) missing += item.title.ifBlank { component?.substringBefore('/') ?: "?" }
        return found
    }

    private fun user(app: NovaApp) = app.profile.takeIf { it >= 0 && "${app.component}#$it" in known } ?: mainUser

    private fun exactId(app: NovaApp) = "${app.component}#${user(app)}".takeIf(known::contains)

    private fun withEdits(settings: Settings): Settings {
        val hidden = backup.hiddenApps.mapNotNull(::exactId).fold(settings) { result, id ->
            result.edit(id) { it.copy(hidden = true) }
        }
        return backup.editedApps.fold(hidden) { result, edit ->
            val id = exactId(edit.app) ?: return@fold result
            val file = edit.icon?.let { image ->
                "${image.contentHashCode().toUInt().toString(16)}.png".also { iconFiles[it] = image }
            }
            result.edit(id) { it.copy(name = edit.name?.ifBlank { null } ?: it.name, icon = file?.let(ICON_FILE::plus) ?: it.icon) }
        }
    }

    private fun settings(): Settings {
        val cells = backup.settings["desktop_cellspecs"]?.split(':').orEmpty()
        val percent = cells.getOrNull(0)?.toFloatOrNull()?.times(100)?.roundToInt()
        return current.copy(
            columns = number("desktop_grid_cols", Settings.COLUMNS) ?: current.columns,
            rows = number("desktop_grid_rows", Settings.ROWS) ?: current.rows,
            dockIcons = number("dock_grid_cols", Settings.DOCK_ICONS) ?: current.dockIcons,
            drawerColumns = number("drawer_app_grid_cols", Settings.DRAWER_COLUMNS) ?: current.drawerColumns,
            iconPack = backup.settings["theme_icon_pack"]?.let(::iconPack) ?: current.iconPack,
            iconPercent = percent?.coerceIn(Settings.ICON_PERCENT) ?: current.iconPercent,
            homeLabels = cells.getOrNull(1)?.toBooleanStrictOrNull() ?: current.homeLabels,
            swipeUp = swipe("gesture_swipe_up") ?: current.swipeUp,
            swipeDown = swipe("gesture_swipe_down") ?: current.swipeDown,
        )
    }

    private fun number(key: String, range: IntRange) = backup.settings[key]?.toIntOrNull()?.coerceIn(range)

    /** Stored as "name:format:package:flag". */
    private fun iconPack(text: String) = text.split(':').getOrNull(2)?.takeIf { '.' in it }

    /** Stored as "label$intent". Returns null for actions that Launcheroo does not have. */
    private fun swipe(key: String): Swipe? {
        val intent = backup.settings[key]?.substringAfter("$#", "")?.takeIf { it.isNotEmpty() } ?: return null
        return when (launcherAction(intent)) {
            "APP_SEARCH" -> Swipe(SwipeAction.SEARCH)
            "EXPAND_STATUS_BAR" -> Swipe(SwipeAction.NOTIFICATIONS)
            "APP_DRAWER", "SHOW_ALL_APPS" -> Swipe(SwipeAction.DRAWER)
            null -> componentOf("#$intent")?.let { "$it#$mainUser" }?.takeIf(known::contains)
                ?.let { Swipe(SwipeAction.APP, it) }
            else -> null
        }
    }

    private fun launcherAction(intent: String?) =
        intent?.split(';')?.find { it.startsWith("S.LAUNCHER_ACTION=") }?.substringAfter('=')

    private fun units(cells: Float) = (cells * UNITS_PER_CELL).roundToInt()
}
