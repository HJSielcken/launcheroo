package nl.sielcken.launcheroo.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** A thin line that shows the position between pages while swiping, then fades out. */
@SuppressLint("ViewConstructor")
class PageIndicator(context: Context, private val pageCount: Int) : View(context) {
    private val paint = Paint().apply { color = Color.WHITE }
    private var position = 0f

    init {
        alpha = 0f
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(position: Float) {
        this.position = position
        animate().cancel()
        alpha = 1f
        animate().alpha(0f).setStartDelay(FADE_DELAY_MS).setDuration(FADE_MS)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val lineWidth = width.toFloat() / pageCount
        canvas.drawRect(position * lineWidth, 0f, (position + 1) * lineWidth, height.toFloat(), paint)
    }

    private companion object {
        const val FADE_DELAY_MS = 400L
        const val FADE_MS = 200L
    }
}
