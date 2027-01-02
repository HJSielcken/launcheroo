package nl.sielcken.launcheroo.widget

import nl.sielcken.launcheroo.home.AppItem
import nl.sielcken.launcheroo.home.CellArea
import nl.sielcken.launcheroo.home.DOCK
import nl.sielcken.launcheroo.home.DragPoint
import nl.sielcken.launcheroo.home.DragSource
import nl.sielcken.launcheroo.home.GridSize
import nl.sielcken.launcheroo.home.HomeGrids
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.home.WidgetItem
import nl.sielcken.launcheroo.home.dropTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WidgetSizeTest {
    private val grids = HomeGrids(page = GridSize(4, 7), dock = GridSize(5, 1))

    @Test
    fun `a widget gets the cells it asks for, or enough for its minimum size`() {
        assertEquals(3, cellsFor(targetCells = 3, minSizePx = 0, cellSizePx = 270f, maxCells = 4))
        assertEquals(2, cellsFor(targetCells = 0, minSizePx = 271, cellSizePx = 270f, maxCells = 4))
        assertEquals(4, cellsFor(targetCells = 9, minSizePx = 0, cellSizePx = 270f, maxCells = 4))
    }

    @Test
    fun `resizing moves one edge in half cells and stops at one cell`() {
        val area = CellArea(x = 2, y = 2, width = 4, height = 4)
        assertEquals(CellArea(1, 2, 5, 4), area.resized(Edge.LEFT, -1))
        assertEquals(CellArea(2, 2, 4, 5), area.resized(Edge.BOTTOM, 1))
        assertEquals(CellArea(4, 2, 2, 4), area.resized(Edge.LEFT, 9))
        assertEquals(CellArea(2, 2, 2, 4), area.resized(Edge.RIGHT, -9))
    }

    @Test
    fun `a new widget goes to the first page with room`() {
        val full = HomeLayout().add(WidgetItem("a/b"), 0, CellArea(0, 0, 8, 13))
        assertEquals(1 to CellArea(0, 0, 8, 4), full.firstFree(8, 4, startPage = 0, grids))
        assertNull(full.firstFree(8, 4, startPage = 3, grids))
    }

    @Test
    fun `a widget lands on half cells, never on top of something or in the dock`() {
        val layout = HomeLayout()
            .add(WidgetItem("a/b"), 0, CellArea(0, 0, 6, 3))
            .add(AppItem("maps"), 0, CellArea(0, 12))
        val widget = DragSource.OnHome(1)
        assertEquals(CellArea(1, 5, 6, 3), dropTarget(layout, grids, widget, DragPoint(0, 2f, 3.25f))?.area)
        assertNull(dropTarget(layout, grids, widget, DragPoint(0, 1f, 6.9f)))
        assertNull(dropTarget(layout, grids, widget, DragPoint(DOCK, 1f, 0.5f)))
    }
}
