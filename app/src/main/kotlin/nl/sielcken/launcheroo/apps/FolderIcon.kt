package nl.sielcken.launcheroo.apps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import kotlin.math.min

/** Draws a folder as up to four small icons on a dark rounded shape with a thin outline. */
fun renderFolderIcon(sizePx: Int, apps: List<Bitmap>): Bitmap {
    val bitmap = createBitmap(sizePx, sizePx)
    val canvas = Canvas(bitmap)
    val shapeSize = sizePx * IconRenderer.ADAPTIVE_SCALE
    val inset = (sizePx - shapeSize) / 2
    val bounds = RectF(inset, inset, sizePx - inset, sizePx - inset)
    val shape = Path().apply { addRoundRect(bounds, shapeSize * 0.38f, shapeSize * 0.38f, Path.Direction.CW) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    paint.color = 0x80121212.toInt()
    canvas.drawPath(shape, paint)

    canvas.save()
    canvas.clipPath(shape)
    val cell = shapeSize / 2
    val iconSize = cell * 0.86f
    for (i in 0 until min(4, apps.size)) {
        val left = inset + (i % 2) * cell + (cell - iconSize) / 2
        // Two apps sit in the middle of the shape, as they have no second row.
        val top = if (apps.size <= 2) inset + (shapeSize - iconSize) / 2
        else inset + (i / 2) * cell + (cell - iconSize) / 2
        canvas.drawBitmap(
            apps[i], null, RectF(left, top, left + iconSize, top + iconSize), Paint(Paint.FILTER_BITMAP_FLAG),
        )
    }
    canvas.restore()

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = sizePx / 80f
    paint.color = 0xA0FFFFFF.toInt()
    canvas.drawPath(shape, paint)
    bitmap.prepareToDraw()
    return bitmap
}
