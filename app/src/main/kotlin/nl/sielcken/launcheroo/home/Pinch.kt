package nl.sielcken.launcheroo.home

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.hypot

/** Recognises two fingers that move towards each other, or apart, wherever they land. */
class Pinch(context: Context, private val onPinch: (inward: Boolean) -> Unit) {
    private val slop = 2 * ViewConfiguration.get(context).scaledTouchSlop
    private var startSpan = 0f
    private var active = false
    private var done = false

    /** Feed every touch event. Returns true from the second finger on, if [mayStart], until all fingers are lifted. */
    fun onTouch(event: MotionEvent, mayStart: Boolean): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                active = false
                done = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (active || mayStart) {
                active = true
                startSpan = spanOf(event)
            }
            MotionEvent.ACTION_MOVE -> if (active && !done) {
                val span = spanOf(event)
                when {
                    span < startSpan * INWARD && startSpan - span > slop -> finish(inward = true)
                    span > startSpan / INWARD && span - startSpan > slop -> finish(inward = false)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (active) done = true
        }
        return active
    }

    private fun finish(inward: Boolean) {
        done = true
        onPinch(inward)
    }

    private fun spanOf(event: MotionEvent) = hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0))

    private companion object {
        const val INWARD = 0.85f
    }
}
