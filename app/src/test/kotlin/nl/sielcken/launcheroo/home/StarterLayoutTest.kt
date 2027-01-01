package nl.sielcken.launcheroo.home

import kotlin.test.Test
import kotlin.test.assertEquals

class StarterLayoutTest {
    private val apps = ('a'..'z').map { it.toString() }
    private val grids = HomeGrids(page = GridSize(4, 7), dock = GridSize(5, 1))

    private fun layout(apps: List<String>, dock: List<String>) =
        starterLayout(apps.map { it to "package.$it" }, dock.map { "package.$it" }, grids, pages = 3)

    private fun HomeLayout.appsOn(page: Int) =
        items.filter { it.page == page }.map { (it.item as AppItem).appId to it.area }

    @Test
    fun `everyday apps come first in the dock and the rest is filled up`() {
        val dock = layout(apps, listOf("p", "m", "p", "missing")).appsOn(DOCK)
        assertEquals(listOf("p", "m", "a", "b", "c"), dock.map { it.first })
        assertEquals(listOf(0, 2, 4, 6, 8), dock.map { it.second.x })
    }

    @Test
    fun `home apps fill the bottom two rows and never repeat the dock`() {
        val home = layout(apps, listOf("p", "m")).appsOn(0)
        assertEquals(listOf("d", "e", "f", "g", "h", "i", "j", "k"), home.map { it.first })
        assertEquals(CellArea(x = 0, y = 10), home.first().second)
        assertEquals(CellArea(x = 6, y = 12), home.last().second)
    }

    @Test
    fun `a phone with few apps still gets a valid layout`() {
        assertEquals(2, layout(listOf("a", "b"), emptyList()).items.size)
    }
}
