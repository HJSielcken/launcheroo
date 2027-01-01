package nl.sielcken.launcheroo.apps

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt

/** Draws app icons once, at the exact size they are shown. */
class IconRenderer(
    private val packages: PackageManager,
    private val sizePx: Int,
    private val densityDpi: Int,
    private val pack: IconPack?,
) {
    fun render(app: App): Bitmap {
        val component = app.info.componentName.flattenToString()
        val fromPack = pack?.iconFor(component, densityDpi)
        val icon = when {
            fromPack != null -> fromPack
            pack?.restylesOthers == true ->
                BitmapDrawable(null, pack.restyle(component, draw(app.info.getIcon(densityDpi)), densityDpi))
            else -> app.info.getIcon(densityDpi)
        }
        return draw(packages.getUserBadgedIcon(icon, app.info.user)).also(Bitmap::prepareToDraw)
    }

    private fun draw(icon: Drawable): Bitmap {
        val bitmap = createBitmap(sizePx, sizePx)
        // Adaptive icons fill their whole shape, so they are inset to look as large as other icons.
        val drawn = if (icon is AdaptiveIconDrawable) (sizePx * ADAPTIVE_SCALE).roundToInt() else sizePx
        val inset = (sizePx - drawn) / 2
        icon.setBounds(inset, inset, inset + drawn, inset + drawn)
        icon.draw(Canvas(bitmap))
        return bitmap
    }

    companion object {
        /** Matches the size of adaptive icons in the reference screenshots. */
        const val ADAPTIVE_SCALE = 0.863f
    }
}
