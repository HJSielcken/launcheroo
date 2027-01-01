package nl.sielcken.launcheroo.settings

import kotlinx.serialization.Serializable

enum class SwipeAction { NONE, SEARCH, DRAWER, NOTIFICATIONS, APP }

/** What a swipe does. [appId] is only used to open an app. */
@Serializable
data class Swipe(val action: SwipeAction, val appId: String? = null)

/** Everything that can be set. The defaults are the owner's Nova Launcher settings. */
@Serializable
data class Settings(
    val columns: Int = 4,
    val rows: Int = 7,
    val dockIcons: Int = 5,
    val drawerColumns: Int = 5,
    /** Package name of an icon pack, or null for the apps' own icons. Those are also used if it is not installed. */
    val iconPack: String? = "com.jndapp.iconpack.minimalist",
    val iconPercent: Int = 125,
    val homeLabels: Boolean = true,
    val swipeUp: Swipe = Swipe(SwipeAction.SEARCH),
    val swipeDown: Swipe = Swipe(SwipeAction.NOTIFICATIONS),
    val dockSwipeUp: Swipe = Swipe(SwipeAction.DRAWER),
) {
    companion object {
        val COLUMNS = 3..8
        val ROWS = 3..12
        val DOCK_ICONS = 3..8
        val DRAWER_COLUMNS = 3..8
        val ICON_PERCENT = 60..160
        const val MAX_PAGES = 9
    }
}
