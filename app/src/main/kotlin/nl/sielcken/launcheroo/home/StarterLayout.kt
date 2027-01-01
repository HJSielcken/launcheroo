package nl.sielcken.launcheroo.home

data class StarterLayout<T>(val dock: List<T>, val home: List<Pair<T, CellArea>>)

/**
 * The layout of a fresh install: everyday apps in the dock, and the bottom two rows filled with
 * the next apps, leaving the space above free for widgets.
 */
fun <T> starterLayout(
    apps: List<T>,
    packageOf: (T) -> String,
    dockPackages: List<String>,
    dockSize: Int,
    grid: GridSize,
): StarterLayout<T> {
    val preferred = dockPackages.distinct().mapNotNull { name -> apps.find { packageOf(it) == name } }
    val dock = (preferred + (apps - preferred.toSet())).take(dockSize)
    val iconRows = minOf(2, grid.rows)
    val home = (apps - dock.toSet()).take(iconRows * grid.columns).mapIndexed { index, app ->
        app to CellArea(
            x = index % grid.columns * UNITS_PER_CELL,
            y = (grid.rows - iconRows + index / grid.columns) * UNITS_PER_CELL,
        )
    }
    return StarterLayout(dock, home)
}
