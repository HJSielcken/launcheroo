package nl.sielcken.launcheroo.home

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeLayoutTest {
    private val grids = HomeGrids(page = GridSize(4, 7), dock = GridSize(5, 1))
    private val topLeft = CellArea(0, 0)
    private val next = CellArea(2, 0)

    /** Maps (1) top left, Mail (2) next to it, and a folder (3) with two apps in the dock. */
    private val layout = HomeLayout()
        .add(AppItem("maps"), 0, topLeft)
        .add(AppItem("mail"), 0, next)
        .add(FolderItem("Music", listOf("player", "radio")), DOCK, topLeft)

    @Test
    fun `placed apps are listed once, from the dock to the last page`() {
        val more = layout
            .add(AppItem("radio"), 1, topLeft)
            .add(AppItem("clock"), 0, CellArea(0, 2))
            .add(WidgetItem("weather"), 0, CellArea(0, 4))
            .add(FolderItem("Games", listOf("chess")), DRAWER, topLeft)
        assertEquals(listOf("player", "radio", "maps", "mail", "clock"), more.placedApps)
    }

    private fun target(source: DragSource, page: Int, x: Float, y: Float) =
        dropTarget(layout, grids, source, DragPoint(page, x, y))

    @Test
    fun `an app moves to an empty cell`() {
        val source = DragSource.OnHome(1)
        val target = target(source, page = 1, x = 3.2f, y = 6.9f)
        assertEquals(DropTarget.Free(1, CellArea(6, 12)), target)
        val moved = layout.drop(source, target!!, "Folder")[1]!!
        assertEquals(1, moved.page)
        assertEquals(CellArea(6, 12), moved.area)
    }

    @Test
    fun `dropping on the middle of an app makes a folder with both`() {
        val source = DragSource.OnHome(1)
        val result = layout.drop(source, target(source, 0, 1.5f, 0.5f)!!, "Folder")
        assertNull(result[1])
        assertEquals(FolderItem("Folder", listOf("mail", "maps")), result[2]!!.item)
    }

    @Test
    fun `dropping on the edge of an app trades places`() {
        val source = DragSource.OnHome(1)
        val result = layout.drop(source, target(source, 0, 1.05f, 0.5f)!!, "Folder")
        assertEquals(next, result[1]!!.area)
        assertEquals(topLeft, result[2]!!.area)
    }

    @Test
    fun `a folder cannot go inside another item`() {
        assertIs<DropTarget.Swap>(target(DragSource.OnHome(3), 0, 1.5f, 0.5f))
    }

    @Test
    fun `an app taken out of a two-app folder leaves the other app behind`() {
        val source = DragSource.InFolder(3, "radio")
        val result = layout.drop(source, target(source, 0, 2.5f, 0.5f)!!, "Folder")
        assertEquals(AppItem("player"), result[3]!!.item)
        assertEquals(AppItem("radio"), result.items.last().item)
    }

    @Test
    fun `an app dropped back on its own folder changes nothing`() {
        val source = DragSource.InFolder(3, "radio")
        assertEquals(layout, layout.drop(source, target(source, DOCK, 0.5f, 0.5f)!!, "Folder"))
    }

    @Test
    fun `uninstalled apps disappear from home and from folders`() {
        val result = layout.keepOnly(setOf("mail", "radio"))
        assertEquals(listOf(AppItem("mail"), AppItem("radio")), result.items.map { it.item })
    }

    @Test
    fun `areas outside the grid are never free`() {
        assertFalse(layout.isFree(0, CellArea(7, 0), grids))
        assertTrue(layout.isFree(0, CellArea(6, 0), grids))
    }

    @Test
    fun `a new item goes to the next page with room`() {
        val full = HomeLayout(pages = 2).add(WidgetItem("weather"), 0, CellArea(0, 0, 8, 14))
        val added = full.addWhereFree(AppItem("maps"), 2, 2, startPage = 0, grids)
        assertEquals(2, added.pages)
        assertEquals(1, added.items.last().page)
    }

    @Test
    fun `a new item gets a new page when every page is full`() {
        val full = HomeLayout(pages = 1).add(WidgetItem("weather"), 0, CellArea(0, 0, 8, 14))
        val added = full.addWhereFree(WidgetItem("clock"), 8, 14, startPage = 0, grids)
        assertEquals(2, added.pages)
        assertEquals(1, added.items.last().page)
    }

    @Test
    fun `a layout survives being saved`() {
        val text = Json.encodeToString(HomeLayout.serializer(), layout)
        assertEquals(layout, Json.decodeFromString(HomeLayout.serializer(), text))
    }
}
