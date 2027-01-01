package nl.sielcken.launcheroo.folder

import android.graphics.Rect

/** Size and position of a folder popup, in pixels. */
data class FolderWindow(val bounds: Rect, val columns: Int, val cellWidth: Int, val cellHeight: Int, val padding: Int) {

    /** The place in the app list under a point, or null outside the window. */
    fun indexAt(x: Float, y: Float, scrollY: Int, appCount: Int): Int? {
        if (!bounds.contains(x.toInt(), y.toInt())) return null
        val column = ((x - bounds.left) / cellWidth).toInt().coerceIn(0, columns - 1)
        val row = ((y - bounds.top - padding + scrollY) / cellHeight).toInt().coerceAtLeast(0)
        return (row * columns + column).coerceIn(0, appCount - 1)
    }
}

/** Two columns for up to four apps, growing to four columns. */
fun folderColumns(appCount: Int): Int = when {
    appCount <= 4 -> 2
    appCount <= 9 -> 3
    else -> 4
}

const val FOLDER_VISIBLE_ROWS = 3

/** Centres a window of [width] by [height] on an icon, then keeps it inside [area]. */
fun placeNear(iconCenterX: Int, iconCenterY: Int, width: Int, height: Int, area: Rect): Rect {
    val left = (iconCenterX - width / 2).coerceIn(area.left, maxOf(area.left, area.right - width))
    val top = (iconCenterY - height / 2).coerceIn(area.top, maxOf(area.top, area.bottom - height))
    return Rect(left, top, left + width, top + height)
}
