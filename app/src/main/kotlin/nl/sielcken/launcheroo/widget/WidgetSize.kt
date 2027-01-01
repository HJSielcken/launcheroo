package nl.sielcken.launcheroo.widget

import nl.sielcken.launcheroo.home.CellArea
import nl.sielcken.launcheroo.home.UNITS_PER_CELL
import kotlin.math.ceil

/** Cells needed along one side: what the widget asks for, or enough for its minimum size. */
fun cellsFor(targetCells: Int, minSizePx: Int, cellSizePx: Float, maxCells: Int): Int {
    val cells = if (targetCells > 0) targetCells else ceil(minSizePx / cellSizePx).toInt()
    return cells.coerceIn(1, maxCells)
}

enum class Edge { LEFT, TOP, RIGHT, BOTTOM }

/** Moves one edge by [units] half cells. A widget never gets smaller than one cell. */
fun CellArea.resized(edge: Edge, units: Int): CellArea = when (edge) {
    Edge.LEFT -> units.coerceAtMost(width - UNITS_PER_CELL).let { copy(x = x + it, width = width - it) }
    Edge.TOP -> units.coerceAtMost(height - UNITS_PER_CELL).let { copy(y = y + it, height = height - it) }
    Edge.RIGHT -> copy(width = (width + units).coerceAtLeast(UNITS_PER_CELL))
    Edge.BOTTOM -> copy(height = (height + units).coerceAtLeast(UNITS_PER_CELL))
}
