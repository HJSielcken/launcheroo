package nl.sielcken.launcheroo.home

/** Home screen and dock settings. The defaults are the owner's Nova Launcher settings. */
data class HomeSettings(
    val columns: Int = 4,
    val rows: Int = 7,
    val pages: Int = 3,
    val dockIcons: Int = 5,
    val iconScale: Float = 1.25f,
    val labelSizeSp: Float = 13f,
)
