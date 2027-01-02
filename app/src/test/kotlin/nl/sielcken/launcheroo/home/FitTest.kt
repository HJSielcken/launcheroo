package nl.sielcken.launcheroo.home

import kotlin.test.Test
import kotlin.test.assertEquals

class FitTest {
    private val small = HomeGrids(page = GridSize(3, 3), dock = GridSize(3, 1))

    @Test
    fun `items that fit stay where they are`() {
        val layout = HomeLayout().add(AppItem("maps"), 0, CellArea(4, 4)).add(AppItem("phone"), DOCK, CellArea(4, 0))
        assertEquals(layout, layout.fit(small))
    }

    @Test
    fun `items outside a smaller grid move to the first free place`() {
        val layout = HomeLayout()
            .add(AppItem("maps"), 0, CellArea(0, 0))
            .add(AppItem("mail"), 0, CellArea(6, 12))
            .add(AppItem("phone"), DOCK, CellArea(8, 0))
        val fitted = layout.fit(small)
        assertEquals(CellArea(0, 4), fitted[2]?.area)
        assertEquals(0 to CellArea(2, 4), fitted[3]?.run { page to area })
    }

    @Test
    fun `a widget that is too large shrinks and gets a new page when nothing is free`() {
        val layout = HomeLayout(pages = 1).add(AppItem("maps"), 0, CellArea(0, 0)).add(WidgetItem("a/b"), 0, CellArea(0, 2, 8, 9))
        val fitted = layout.fit(small)
        assertEquals(1 to CellArea(0, 0, 6, 6), fitted[2]?.run { page to area })
        assertEquals(2, fitted.pages)
    }

    @Test
    fun `removing a page takes an empty one and keeps the rest in order`() {
        val layout = HomeLayout(pages = 3).add(AppItem("maps"), 0, CellArea(0, 0)).add(AppItem("mail"), 2, CellArea(0, 0))
        val removed = layout.removePage()
        assertEquals(2, removed.pages)
        assertEquals(1, removed[2]?.page)
        assertEquals(false, removed.canRemovePage)
        assertEquals(removed, removed.removePage())
    }

    @Test
    fun `a removed item returns to its place, or to a free one`() {
        val layout = HomeLayout().add(AppItem("maps"), 0, CellArea(0, 0))
        val maps = layout.items.single()
        assertEquals(layout, layout.remove(1).restore(maps, small))
        val taken = HomeLayout(items = listOf(PlacedItem(2, 0, CellArea(0, 0), AppItem("mail"))))
        assertEquals(CellArea(0, 4), taken.restore(maps, small)[1]?.area)
    }

    @Test
    fun `a page in use is never removed`() {
        val layout = HomeLayout().add(AppItem("maps"), 1, CellArea(0, 0))
        assertEquals(2, layout.withPages(1).pages)
        assertEquals(5, layout.withPages(5).pages)
    }
}
