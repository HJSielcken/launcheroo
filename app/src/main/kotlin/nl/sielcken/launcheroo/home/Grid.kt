package nl.sielcken.launcheroo.home

/** Half cells per cell. Items can sit on, and span, half cells. */
const val UNITS_PER_CELL = 2

/** Position and size of an item, in half cells. */
data class CellArea(
    val x: Int,
    val y: Int,
    val width: Int = UNITS_PER_CELL,
    val height: Int = UNITS_PER_CELL,
)

data class GridSize(val columns: Int, val rows: Int) {
    val unitsX get() = columns * UNITS_PER_CELL
    val unitsY get() = rows * UNITS_PER_CELL
}

/**
 * Pixel position of a grid line. Neighbouring items share the same line, so there are never gaps
 * between them, and the last line is always exactly the edge of the screen.
 */
fun gridLine(index: Int, units: Int, sizePx: Int): Int = (index.toLong() * sizePx / units).toInt()
