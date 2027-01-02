package nl.sielcken.launcheroo.home

import kotlin.math.abs
import kotlin.math.roundToInt

/** What is being dragged: something already on home, an app from a folder, or an app from the drawer. */
sealed interface DragSource {
    data class OnHome(val id: Long) : DragSource
    data class InFolder(val folderId: Long, val appId: String) : DragSource
    data class NewApp(val appId: String) : DragSource
}

/** Where the finger is, in cells: the middle of the first cell is 0.5, 0.5. */
data class DragPoint(val page: Int, val x: Float, val y: Float)

sealed interface DropTarget {
    val page: Int
    val area: CellArea

    data class Free(override val page: Int, override val area: CellArea) : DropTarget
    data class Folder(override val page: Int, override val area: CellArea, val onto: Long) : DropTarget

    /** In the feed, above the widget [before] or at the end. [area] is where it lands. */
    data class Feed(override val area: CellArea, val before: Long?) : DropTarget {
        override val page get() = FEED
    }

    data class Swap(override val page: Int, override val area: CellArea, val with: Long) : DropTarget
}

/** How close to the middle of an icon a drop makes a folder, in cells. */
private const val FOLDER_RADIUS = 0.3f

/** Finds out what letting go at [point] would do, or null when nothing fits there. */
fun dropTarget(layout: HomeLayout, grids: HomeGrids, source: DragSource, point: DragPoint): DropTarget? {
    val grid = grids.of(point.page)
    val moving = (source as? DragSource.OnHome)?.let { layout[it.id] ?: return null }
    if (point.page == FEED) return moving?.takeIf { it.item is WidgetItem }?.let { feedTarget(layout, grid, it, point) }
    if (moving?.item is WidgetItem) {
        if (point.page == DOCK) return null
        // A widget from the feed can be higher than a page.
        val size = moving.area.copy(height = moving.area.height.coerceAtMost(grid.unitsY))
        val area = size.copy(
            x = (point.x * UNITS_PER_CELL - size.width / 2f).roundToInt().coerceIn(0, maxOf(0, grid.unitsX - size.width)),
            y = (point.y * UNITS_PER_CELL - size.height / 2f).roundToInt().coerceIn(0, maxOf(0, grid.unitsY - size.height)),
        )
        return DropTarget.Free(point.page, area).takeIf { layout.isFree(point.page, area, grids, moving.id) }
    }

    val column = point.x.toInt().coerceIn(0, grid.columns - 1)
    val row = point.y.toInt().coerceIn(0, grid.rows - 1)
    val area = CellArea(column * UNITS_PER_CELL, row * UNITS_PER_CELL)
    if (layout.isFree(point.page, area, grids, moving?.id)) return DropTarget.Free(point.page, area)

    val there = layout.items.find { it.page == point.page && it.id != moving?.id && it.area.overlaps(area) }
        ?: return null
    if (there.item is WidgetItem) return null
    val nearMiddle = abs(point.x - column - 0.5f) < FOLDER_RADIUS && abs(point.y - row - 0.5f) < FOLDER_RADIUS
    return when {
        nearMiddle && moving?.item !is FolderItem -> DropTarget.Folder(there.page, there.area, there.id)
        moving != null && moving.area.width == there.area.width && moving.area.height == there.area.height ->
            DropTarget.Swap(there.page, there.area, there.id)
        else -> null
    }
}

private fun feedTarget(layout: HomeLayout, grid: GridSize, moving: PlacedItem, point: DragPoint): DropTarget {
    val width = moving.area.width
    val x = (point.x * UNITS_PER_CELL - width / 2f).roundToInt().coerceIn(0, maxOf(0, grid.unitsX - width))
    val before = layout.feed.find {
        it.id != moving.id && it.area.y + it.area.height / 2f > point.y * UNITS_PER_CELL
    }?.id
    val landed = layout.moveInFeed(moving.id, moving.area.copy(x = x), before)[moving.id]
    return DropTarget.Feed(landed!!.area, before)
}

fun HomeLayout.drop(source: DragSource, target: DropTarget, newFolderName: String): HomeLayout {
    val appId = when (source) {
        is DragSource.InFolder -> source.appId
        is DragSource.NewApp -> source.appId
        is DragSource.OnHome -> (get(source.id)?.item as? AppItem)?.appId
    }
    return when (target) {
        is DropTarget.Free -> when (source) {
            is DragSource.OnHome -> place(source.id, target.page, target.area)
            is DragSource.NewApp -> add(AppItem(source.appId), target.page, target.area)
            is DragSource.InFolder ->
                add(AppItem(source.appId), target.page, target.area).removeFromFolder(source.folderId, source.appId)
        }
        is DropTarget.Feed -> if (source is DragSource.OnHome) moveInFeed(source.id, target.area, target.before) else this
        is DropTarget.Swap -> if (source is DragSource.OnHome) swap(source.id, target.with) else this
        is DropTarget.Folder -> when {
            appId == null || (source as? DragSource.InFolder)?.folderId == target.onto -> this
            source is DragSource.OnHome -> remove(source.id).addToFolder(target.onto, listOf(appId), newFolderName)
            source is DragSource.InFolder ->
                addToFolder(target.onto, listOf(appId), newFolderName).removeFromFolder(source.folderId, appId)
            else -> addToFolder(target.onto, listOf(appId), newFolderName)
        }
    }
}
