package nl.sielcken.launcheroo.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FeedTest {
    private val grids = HomeGrids(page = GridSize(4, 7), dock = GridSize(5, 1))

    private fun HomeLayout.widget(name: String, width: Int, height: Int) = addToFeed(WidgetItem(name), width, height, grids)
    private fun HomeLayout.order() = feed.map { (it.item as WidgetItem).provider }
    private fun HomeLayout.drag(id: Long, page: Int, x: Float, y: Float): HomeLayout {
        val source = DragSource.OnHome(id)
        return drop(source, dropTarget(this, grids, source, DragPoint(page, x, y))!!, "Folder")
    }

    /** Full-width widgets of 2, 3 and 9 cells high. */
    private val layout = HomeLayout().widget("a", 8, 4).widget("b", 8, 6).widget("c", 8, 18)

    @Test
    fun `widgets go below each other, past the end of the screen`() {
        assertEquals(listOf(0, 4, 10), layout.feed.map { it.area.y })
    }

    @Test
    fun `small widgets go side by side`() {
        val areas = HomeLayout().widget("a", 4, 4).widget("b", 4, 4).widget("c", 4, 4).feed.map { it.area }
        assertEquals(listOf(CellArea(0, 0, 4, 4), CellArea(4, 0, 4, 4), CellArea(0, 4, 4, 4)), areas)
    }

    @Test
    fun `removing a widget leaves no gap, and undo puts it back in its place`() {
        val removed = layout.remove(1)
        assertEquals(listOf(0, 6), removed.feed.map { it.area.y })
        assertEquals(layout.feed, removed.restore(layout[1]!!, grids).feed)
    }

    @Test
    fun `undo also puts back a neighbour that moved up past the removed widget`() {
        val before = HomeLayout().widget("left", 4, 2).widget("right", 4, 4).widget("wide", 8, 4).widget("below", 4, 4)
        val removed = before.remove(3)
        assertEquals(2, removed[4]!!.area.y)
        assertEquals(before.feed, removed.restore(before[3]!!, grids, before.feed).feed)
    }

    @Test
    fun `dragging changes the order`() {
        assertEquals(listOf("b", "a", "c"), layout.drag(1, FEED, 2f, 4f).order())
        assertEquals(listOf("c", "a", "b"), layout.drag(3, FEED, 2f, 0.5f).order())
        assertEquals(layout.feed, layout.drag(1, FEED, 2f, 1.5f).feed)
    }

    @Test
    fun `a widget moves between home and the feed`() {
        val home = layout.drag(1, page = 0, x = 2f, y = 1f)
        assertEquals(0, home[1]!!.page)
        assertEquals(listOf(0, 6), home.feed.map { it.area.y })
        assertEquals(listOf("a", "b", "c"), home.drag(1, FEED, 2f, 0.5f).order())
    }

    @Test
    fun `apps cannot go in the feed`() {
        val withApp = layout.add(AppItem("maps"), 0, CellArea(0, 0))
        assertNull(dropTarget(withApp, grids, DragSource.OnHome(4), DragPoint(FEED, 1f, 1f)))
        assertNull(dropTarget(withApp, grids, DragSource.NewApp("mail"), DragPoint(FEED, 1f, 30f)))
    }

    @Test
    fun `resizing moves the widgets below it`() {
        val resized = layout.place(1, FEED, CellArea(0, 0, 8, 7))
        assertEquals(listOf(0, 7, 13), resized.feed.map { it.area.y })
    }

    @Test
    fun `a narrower grid keeps the feed and its order`() {
        val narrow = layout.fit(HomeGrids(GridSize(3, 7), GridSize(5, 1)))
        assertEquals(listOf("a", "b", "c"), narrow.order())
        assertEquals(listOf(6, 6, 6), narrow.feed.map { it.area.width })
        assertEquals(layout.pages, narrow.pages)
    }
}
