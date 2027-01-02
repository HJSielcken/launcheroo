package nl.sielcken.launcheroo.home

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The page number of the dock. Home pages count from 0. */
const val DOCK = -1

/** The page number of folders in the app drawer. They have no position; they are sorted by name. */
const val DRAWER = -2

/** The page number of the widget feed, left of the first home page. Its rows have no end. */
const val FEED = -3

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

    val drawerFolders: List<PlacedItem>
        get() = items.filter { it.page == DRAWER && it.item is FolderItem }
            .sortedBy { (it.item as FolderItem).name.lowercase() }

    /** The widgets in the feed, from top to bottom. */
    val feed: List<PlacedItem> get() = feedFrom(first = null)

    /** Of widgets that start on the same row, [first] comes first. */
    private fun feedFrom(first: Long?) = items.filter { it.page == FEED }
        .sortedWith(compareBy({ it.area.y }, { it.id != first }, { it.area.x }))

    /** Every app the user gave a place: the dock first, then the home pages from top to bottom. */
    val placedApps: List<String>
        get() = items.filter { it.page != DRAWER }
            .sortedWith(compareBy({ it.page }, { it.area.y }, { it.area.x }))
            .flatMap { placed ->
                when (val item = placed.item) {
                    is AppItem -> listOf(item.appId)
                    is FolderItem -> item.appIds
                    is WidgetItem -> emptyList()
                }
            }
            .distinct()

    operator fun get(id: Long): PlacedItem? = items.find { it.id == id }

    fun isFree(page: Int, area: CellArea, grids: HomeGrids, ignoring: Long? = null) =
        area in grids.of(page) && items.none { it.page == page && it.id != ignoring && it.area.overlaps(area) }

    fun add(item: HomeItem, page: Int, area: CellArea) = copy(items = items + PlacedItem(nextId, page, area, item))

    fun remove(id: Long) = copy(items = items.filter { it.id != id }).stackFeed()

    fun replace(id: Long, item: HomeItem) = edit(id) { it.copy(item = item) }

    fun place(id: Long, page: Int, area: CellArea) = edit(id) { it.copy(page = page, area = area) }.stackFeed(first = id)

    /** Puts a new widget at the end of the feed, beside the last ones if there is room. */
    fun addToFeed(item: WidgetItem, width: Int, height: Int, grids: HomeGrids): HomeLayout {
        val area = (0..grids.page.unitsX - width step UNITS_PER_CELL)
            .map { x -> CellArea(x, 0, width, height).below(feed) }
            .minBy { it.y }
        return add(item, FEED, area)
    }

    /** Moves a widget to the place in the feed above [before], or to the end. The others make room. */
    fun moveInFeed(id: Long, area: CellArea, before: Long?): HomeLayout {
        val moving = get(id) ?: return this
        val order = feed.filterTo(ArrayList()) { it.id != id }
        val index = order.indexOfFirst { it.id == before }
        order.add(if (index < 0) order.size else index, moving.copy(page = FEED, area = area))
        return withFeed(order)
    }

    /** Lets every widget in the feed move up until it touches the one above, so there are no gaps. */
    private fun stackFeed(first: Long? = null) = withFeed(feedFrom(first))

    private fun withFeed(order: List<PlacedItem>): HomeLayout {
        if (order.isEmpty()) return this
        val stacked = ArrayList<PlacedItem>()
        for (placed in order) stacked += placed.copy(area = placed.area.below(stacked))
        val ids = order.mapTo(HashSet()) { it.id }
        return copy(items = items.filter { it.id !in ids } + stacked)
    }

    private fun CellArea.below(others: List<PlacedItem>) = copy(
        y = others.filter { it.area.x < x + width && x < it.area.x + it.area.width }
            .maxOfOrNull { it.area.y + it.area.height } ?: 0,
    )

    /**
     * The first place with room for [width] by [height], looking on [startPage] and the pages after it.
     * Icons start at the bottom, where a thumb reaches them, and widgets at the top.
     */
    fun firstFree(width: Int, height: Int, startPage: Int, grids: HomeGrids): Pair<Int, CellArea>? {
        val rows = 0..grids.page.unitsY - height step UNITS_PER_CELL
        for (page in startPage until pages) {
            for (y in if (height <= UNITS_PER_CELL) rows.reversed() else rows) {
                for (x in 0..grids.page.unitsX - width step UNITS_PER_CELL) {
                    val area = CellArea(x, y, width, height)
                    if (isFree(page, area, grids)) return page to area
                }
            }
        }
        return null
    }

    /** Adds [item] in the first place with room for it, on a new last page when there is none. */
    fun addWhereFree(item: HomeItem, width: Int, height: Int, startPage: Int, grids: HomeGrids): HomeLayout {
        val roomy = if (firstFree(width, height, startPage, grids) != null) this else copy(pages = pages + 1)
        val (page, area) = roomy.firstFree(width, height, startPage, grids) ?: return this
        return roomy.add(item, page, area)
    }

    /** Makes everything fit: items outside the grids or on top of another one move to the first free place, on new pages if needed. */
    fun fit(grids: HomeGrids, firstInFeed: Long? = null): HomeLayout {
        fun size(placed: PlacedItem) = placed.area.copy(
            width = placed.area.width.coerceAtMost(grids.page.unitsX),
            height = placed.area.height.coerceAtMost(grids.page.unitsY),
        )
        var layout = copy(items = emptyList())
        val outside = ArrayList<PlacedItem>()
        for (placed in items) {
            if (placed.page == FEED) {
                val width = placed.area.width.coerceAtMost(grids.page.unitsX)
                val area = placed.area.copy(x = placed.area.x.coerceAtMost(grids.page.unitsX - width), width = width)
                layout = layout.copy(items = layout.items + placed.copy(area = area))
                continue
            }
            val fits = placed.page == DRAWER || placed.page < pages && layout.isFree(placed.page, placed.area, grids)
            if (fits) layout = layout.copy(items = layout.items + placed) else outside += placed
        }
        for (placed in outside) {
            val (_, _, width, height) = size(placed)
            val startPage = placed.page.coerceIn(0, layout.pages - 1)
            val (page, area) = layout.firstFree(width, height, startPage, grids)
                ?: (layout.pages to CellArea(0, 0, width, height))
            layout = layout.copy(
                items = layout.items + placed.copy(page = page, area = area),
                pages = maxOf(layout.pages, page + 1),
            )
        }
        return layout.stackFeed(firstInFeed)
    }

    /** Sets the number of pages, but never removes a page that has something on it. */
    fun withPages(count: Int) = copy(pages = maxOf(count, 1, (items.maxOfOrNull { it.page } ?: 0) + 1))

    /** The last page with nothing on it, or null. */
    private val emptyPage get() = (pages - 1 downTo 0).find { page -> items.none { it.page == page } }

    val canRemovePage get() = pages > 1 && emptyPage != null

    /** Removes the last empty page. Pages after it move up. */
    fun removePage(): HomeLayout {
        val empty = emptyPage?.takeIf { pages > 1 } ?: return this
        return copy(items = items.map { if (it.page > empty) it.copy(page = it.page - 1) else it }, pages = pages - 1)
    }

    /** Puts a removed item back, in its old place if that is still free. [feedBefore] is where the feed's widgets were. */
    fun restore(item: PlacedItem, grids: HomeGrids, feedBefore: List<PlacedItem> = emptyList()): HomeLayout {
        if (get(item.id) != null) return this
        val before = feedBefore.associate { it.id to it.area }
        val back = items.map { placed ->
            val area = before[placed.id]?.takeIf { placed.page == FEED } ?: return@map placed
            placed.copy(area = placed.area.copy(x = area.x, y = area.y))
        }
        return copy(items = back + item).fit(grids, firstInFeed = item.id)
    }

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

    /** Puts an app in one drawer folder, or in none when [folder] is null. */
    fun moveInDrawer(appId: String, folder: Long?): HomeLayout {
        val removed = drawerFolders.fold(this) { layout, placed ->
            if (placed.id != folder && appId in (placed.item as FolderItem).appIds) layout.removeFromFolder(placed.id, appId)
            else layout
        }
        return if (folder == null) removed else removed.addToFolder(folder, listOf(appId), newFolderName = "")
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
        1 -> if (get(id)?.page == DRAWER) replace(id, folder.copy(appIds = appIds))
        else replace(id, AppItem(appIds.single()))
        else -> replace(id, folder.copy(appIds = appIds))
    }

    private fun edit(id: Long, change: (PlacedItem) -> PlacedItem) =
        copy(items = items.map { if (it.id == id) change(it) else it })
}
