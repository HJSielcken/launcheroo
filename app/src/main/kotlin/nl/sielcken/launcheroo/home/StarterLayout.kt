package nl.sielcken.launcheroo.home

/**
 * The layout of a fresh install: everyday apps in the dock, and the bottom two rows filled with
 * the next apps, leaving the space above free for widgets. [apps] pairs app ids with package names.
 */
fun starterLayout(
    apps: List<Pair<String, String>>,
    dockPackages: List<String>,
    grids: HomeGrids,
    pages: Int,
): HomeLayout {
    val ids = apps.map { it.first }
    val preferred = dockPackages.distinct().mapNotNull { name -> apps.find { it.second == name }?.first }
    val dock = (preferred + (ids - preferred.toSet())).take(grids.dock.columns)
    val grid = grids.page
    val iconRows = minOf(2, grid.rows)
    val home = (ids - dock.toSet()).take(iconRows * grid.columns)

    var layout = HomeLayout(pages = pages, ready = true)
    dock.forEachIndexed { index, id -> layout = layout.add(AppItem(id), DOCK, CellArea(index * UNITS_PER_CELL, 0)) }
    home.forEachIndexed { index, id ->
        val area = CellArea(
            x = index % grid.columns * UNITS_PER_CELL,
            y = (grid.rows - iconRows + index / grid.columns) * UNITS_PER_CELL,
        )
        layout = layout.add(AppItem(id), 0, area)
    }
    return layout
}
