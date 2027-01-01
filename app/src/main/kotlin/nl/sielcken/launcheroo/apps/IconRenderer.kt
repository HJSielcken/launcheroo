package nl.sielcken.launcheroo.apps

import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import kotlin.math.roundToInt

/** Draws app icons once, at the exact size they are shown. */
class IconRenderer(private val sizePx: Int, private val densityDpi: Int) {

    fun render(app: LauncherActivityInfo): Bitmap {
        val icon = app.getBadgedIcon(densityDpi)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        // Adaptive icons fill their whole shape, so they are inset to look as large as other icons.
        val drawn = if (icon is AdaptiveIconDrawable) (sizePx * ADAPTIVE_SCALE).roundToInt() else sizePx
        val inset = (sizePx - drawn) / 2
        icon.setBounds(inset, inset, inset + drawn, inset + drawn)
        icon.draw(Canvas(bitmap))
        bitmap.prepareToDraw()
        return bitmap
    }

    private companion object {
        /** Matches the size of adaptive icons in the reference screenshots. */
        const val ADAPTIVE_SCALE = 0.863f
    }
}
