package nl.sielcken.launcheroo.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StarterLayoutTest {
    private val apps = ('a'..'z').map { it.toString() }

    private fun layout(apps: List<String>, dock: List<String>) =
        starterLayout(apps, { it }, dock, dockSize = 5, grid = GridSize(columns = 4, rows = 7))

    @Test
    fun `everyday apps come first in the dock and the rest is filled up`() {
        assertEquals(listOf("p", "m", "a", "b", "c"), layout(apps, listOf("p", "m", "p", "missing")).dock)
    }

    @Test
    fun `home apps fill the bottom two rows and never repeat the dock`() {
        val result = layout(apps, listOf("p", "m"))
        assertEquals(8, result.home.size)
        assertEquals(CellArea(x = 0, y = 10), result.home.first().second)
        assertEquals(CellArea(x = 6, y = 12), result.home.last().second)
        assertTrue(result.home.none { (app, _) -> app in result.dock })
    }

    @Test
    fun `a phone with few apps still gets a valid layout`() {
        val result = layout(listOf("a", "b"), emptyList())
        assertEquals(listOf("a", "b"), result.dock)
        assertTrue(result.home.isEmpty())
    }
}
