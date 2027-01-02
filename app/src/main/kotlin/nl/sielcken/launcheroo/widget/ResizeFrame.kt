package nl.sielcken.launcheroo.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import nl.sielcken.launcheroo.home.CellArea
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A frame with handles on the [edges] of a widget. Touching outside it, or tapping inside it, finishes resizing. */
@SuppressLint("ViewConstructor")
class ResizeFrame(
    context: Context,
    private val start: CellArea,
    private val unitWidth: Float,
    private val unitHeight: Float,
    /** Where an area is, in this view's coordinates. */
    private val boundsOf: (CellArea) -> RectF,
    private val edges: List<Edge>,
    /** Handles stay above this, also when the widget goes on below the screen. */
    private val bottomLimit: Float,
    /** The area that the widget gets when it is given this one, or null when that is not possible. */
    private val resultOf: (CellArea) -> CellArea?,
    private val onResize: (CellArea) -> Unit,
    private val onDone: () -> Unit,
) : View(context) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        strokeWidth = 2 * density
        setShadowLayer(3 * density, 0f, 0f, 0xFF000000.toInt())
    }
    private var area = start
    private var asked = start
    private var dragStart = start
    private var edge: Edge? = null
    private var downX = 0f
    private var downY = 0f

    override fun onDraw(canvas: Canvas) {
        val bounds = boundsOf(area)
        keepBackGestureAway(bounds)
        paint.style = Paint.Style.STROKE
        canvas.drawRoundRect(bounds, 16 * density, 16 * density, paint)
        paint.style = Paint.Style.FILL
        edges.forEach { edge ->
            val (x, y) = handle(edge, bounds)
            canvas.drawCircle(x, y, 7 * density, paint)
        }
    }

    /** Dragging a handle at the side of the screen would otherwise go back. */
    private fun keepBackGestureAway(bounds: RectF) {
        val reach = (28 * density).roundToInt()
        systemGestureExclusionRects = edges.filter { it == Edge.LEFT || it == Edge.RIGHT }.map {
            val (x, y) = handle(it, bounds)
            Rect(x.roundToInt() - reach, y.roundToInt() - reach, x.roundToInt() + reach, y.roundToInt() + reach)
        }
    }

    /** Handles stay on screen, also when the widget touches the edge. */
    private fun handle(edge: Edge, bounds: RectF): Pair<Float, Float> {
        val margin = 8 * density
        return when (edge) {
            Edge.LEFT -> bounds.left.coerceAtLeast(margin) to bounds.centerY()
            Edge.RIGHT -> bounds.right.coerceAtMost(width - margin) to bounds.centerY()
            Edge.TOP -> bounds.centerX() to bounds.top
            Edge.BOTTOM -> bounds.centerX() to bounds.bottom.coerceAtMost(bottomLimit - margin)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragStart = area
                asked = area
                val bounds = boundsOf(area)
                edge = edges.filter {
                    val (x, y) = handle(it, bounds)
                    abs(event.x - x) < 28 * density && abs(event.y - y) < 28 * density
                }.minByOrNull {
                    val (x, y) = handle(it, bounds)
                    abs(event.x - x) + abs(event.y - y)
                }
                if (edge == null && !bounds.contains(event.x, event.y)) onDone()
            }

            // A widget can fill the whole page, which leaves nothing outside it to touch.
            MotionEvent.ACTION_UP ->
                if (edge == null && hypot(event.x - downX, event.y - downY) < touchSlop) onDone()

            MotionEvent.ACTION_MOVE -> {
                val edge = edge ?: return true
                val units = when (edge) {
                    Edge.LEFT, Edge.RIGHT -> (event.x - downX) / unitWidth
                    Edge.TOP, Edge.BOTTOM -> (event.y - downY) / unitHeight
                }.roundToInt()
                val resized = dragStart.resized(edge, units)
                if (resized == asked) return true
                area = resultOf(resized) ?: return true
                asked = resized
                onResize(resized)
                invalidate()
            }
        }
        return true
    }
}
