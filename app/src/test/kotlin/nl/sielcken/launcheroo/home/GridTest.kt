package nl.sielcken.launcheroo.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GridTest {
    private val grid = GridSize(columns = 4, rows = 7)

    @Test
    fun `a full-width item touches both screen edges`() {
        assertEquals(0, gridLine(0, grid.unitsX, 1080))
        assertEquals(1080, gridLine(grid.unitsX, grid.unitsX, 1080))
    }

    @Test
    fun `cells differ by at most one pixel when the size does not divide evenly`() {
        val height = 2003
        val sizes = (0 until grid.unitsY).map {
            gridLine(it + 1, grid.unitsY, height) - gridLine(it, grid.unitsY, height)
        }
        assertEquals(height, sizes.sum())
        assertTrue(sizes.max() - sizes.min() <= 1)
    }

    @Test
    fun `half cells fall in the middle of a cell`() {
        assertEquals(135, gridLine(1, grid.unitsX, 1080))
    }
}
