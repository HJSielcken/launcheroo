package nl.sielcken.launcheroo.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.roundToInt
import nl.sielcken.launcheroo.R

/** A thin line that shows the position between pages while swiping, then fades out. */
class PageIndicator(context: Context) : View(context) {
    var pageCount = 1
    private val paint = Paint().apply { color = Color.WHITE }
    private var position = 0f
    private var spokenPage = 1

    init {
        alpha = 0f
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }

    fun show(position: Float) {
        this.position = position
        animate().cancel()
        alpha = 1f
        val page = position.roundToInt() + 1
        if (page != spokenPage) {
            spokenPage = page
            contentDescription = if (page < 1) resources.getString(R.string.feed)
            else resources.getString(R.string.page_of, page, pageCount)
        }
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
