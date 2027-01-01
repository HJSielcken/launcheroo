package nl.sielcken.launcheroo.home

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The page number of the dock. Home pages count from 0. */
const val DOCK = -1

@Serializable
sealed interface HomeItem

@Serializable
@SerialName("app")
data class AppItem(val appId: String) : HomeItem

@Serializable
@SerialName("folder")
data class FolderItem(
    val name: String,
    val appIds: List<String>,
    /** Tapping opens the first app, and the folder looks like that app. */
    val tapOpensFirst: Boolean = false,
    val swipeOpens: Boolean = true,
) : HomeItem

@Serializable
@SerialName("widget")
data class WidgetItem(
    /** Package and class of the widget, as in ComponentName.flattenToString. */
    val provider: String,
    /** Android's id for this widget, or 0 while it still has to be set up. */
    val widgetId: Int = 0,
) : HomeItem

@Serializable
data class PlacedItem(val id: Long, val page: Int, val area: CellArea, val item: HomeItem)

data class HomeGrids(val page: GridSize, val dock: GridSize) {
    fun of(page: Int) = if (page == DOCK) dock else this.page
}

/** Everything on the home pages and in the dock. All changes return a new layout. */
@Serializable
data class HomeLayout(
    val items: List<PlacedItem> = emptyList(),
    val pages: Int = 3,
    /** False until the first start has put apps on the home screen. */
    val ready: Boolean = false,
) {
    private val nextId get() = (items.maxOfOrNull { it.id } ?: 0) + 1

    operator fun get(id: Long): PlacedItem? = items.find { it.id == id }

    fun isFree(page: Int, area: CellArea, grids: HomeGrids, ignoring: Long? = null) =
        area in grids.of(page) && items.none { it.page == page && it.id != ignoring && it.area.overlaps(area) }

    fun add(item: HomeItem, page: Int, area: CellArea) = copy(items = items + PlacedItem(nextId, page, area, item))

    fun remove(id: Long) = copy(items = items.filter { it.id != id })

    fun replace(id: Long, item: HomeItem) = edit(id) { it.copy(item = item) }

    fun place(id: Long, page: Int, area: CellArea) = edit(id) { it.copy(page = page, area = area) }

    /** The first place with room for [width] by [height], looking on [startPage] and the pages after it. */
    fun firstFree(width: Int, height: Int, startPage: Int, grids: HomeGrids): Pair<Int, CellArea>? {
        for (page in startPage until pages) {
            for (y in 0..grids.page.unitsY - height step UNITS_PER_CELL) {
                for (x in 0..grids.page.unitsX - width step UNITS_PER_CELL) {
                    val area = CellArea(x, y, width, height)
                    if (isFree(page, area, grids)) return page to area
                }
            }
        }
        return null
    }

    /** Makes everything fit: items outside the grids move to the first free place, on new pages if needed. */
    fun fit(grids: HomeGrids): HomeLayout {
        fun size(placed: PlacedItem) = placed.area.copy(
            width = placed.area.width.coerceAtMost(grids.page.unitsX),
            height = placed.area.height.coerceAtMost(grids.page.unitsY),
        )
        val (inside, outside) = items.partition { it.area in grids.of(it.page) }
        var layout = copy(items = inside)
        for (placed in outside) {
            val (_, _, width, height) = size(placed)
            val startPage = placed.page.coerceAtLeast(0)
            val (page, area) = layout.firstFree(width, height, startPage, grids)
                ?: (layout.pages to CellArea(0, 0, width, height))
            layout = layout.copy(
                items = layout.items + placed.copy(page = page, area = area),
                pages = maxOf(layout.pages, page + 1),
            )
        }
        return layout
    }

    /** Sets the number of pages, but never removes a page that has something on it. */
    fun withPages(count: Int) = copy(pages = maxOf(count, 1, (items.maxOfOrNull { it.page } ?: 0) + 1))

    /** Two items of the same size trade places. */
    fun swap(first: Long, second: Long): HomeLayout {
        val a = get(first) ?: return this
        val b = get(second) ?: return this
        return place(first, b.page, b.area).place(second, a.page, a.area)
    }

    /** Puts [apps] in the folder at [target], or makes a folder when an app is there. */
    fun addToFolder(target: Long, apps: List<String>, newFolderName: String): HomeLayout =
        when (val item = get(target)?.item) {
            is AppItem -> replace(target, FolderItem(newFolderName, (listOf(item.appId) + apps).distinct()))
            is FolderItem -> replace(target, item.copy(appIds = (item.appIds + apps).distinct()))
            else -> this
        }

    /** Takes an app out. A folder with one app left becomes that app; an empty one disappears. */
    fun removeFromFolder(folder: Long, appId: String): HomeLayout {
        val item = get(folder)?.item as? FolderItem ?: return this
        return withApps(folder, item, item.appIds - appId)
    }

    /** Drops apps that are no longer installed. */
    fun keepOnly(installed: Set<String>): HomeLayout = items.fold(this) { layout, placed ->
        when (val item = placed.item) {
            is AppItem -> if (item.appId in installed) layout else layout.remove(placed.id)
            is FolderItem -> {
                val left = item.appIds.filter { it in installed }
                if (left.size == item.appIds.size) layout else layout.withApps(placed.id, item, left)
            }
            // A widget can return after an update of its app, so only its owner removes it.
            is WidgetItem -> layout
        }
    }

    private fun withApps(id: Long, folder: FolderItem, appIds: List<String>) = when (appIds.size) {
        0 -> remove(id)
        1 -> replace(id, AppItem(appIds.single()))
        else -> replace(id, folder.copy(appIds = appIds))
    }

    private fun edit(id: Long, change: (PlacedItem) -> PlacedItem) =
        copy(items = items.map { if (it.id == id) change(it) else it })
}
