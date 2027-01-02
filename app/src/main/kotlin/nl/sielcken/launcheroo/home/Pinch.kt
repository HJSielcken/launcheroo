package nl.sielcken.launcheroo.home

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot

/** Follows two fingers that move towards each other, or apart, wherever they land. */
class Pinch(
    context: Context,
    /** How far the fingers are apart, compared to where they started. */
    private val onPinch: (scale: Float) -> Unit,
    private val onEnd: () -> Unit,
) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var startSpan = 0f
    private var active = false
    private var following = false
    private var done = false

    /** Feed every touch event. Returns true from the second finger on, if [mayStart], until all fingers are lifted. */
    fun onTouch(event: MotionEvent, mayStart: Boolean): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                end()
                active = false
                done = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (!active && mayStart) {
                active = true
                startSpan = spanOf(event)
            }
            MotionEvent.ACTION_MOVE -> if (active && !done) {
                val span = spanOf(event)
                if (following) {
                    onPinch(span / startSpan)
                } else if (abs(span - startSpan) > slop) {
                    following = true
                    startSpan = span // Starts here, so nothing jumps.
                }
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (active) {
                done = true
                end()
            }
        }
        return active
    }

    private fun end() {
        if (following) onEnd()
        following = false
    }

    private fun spanOf(event: MotionEvent) =
        hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0)).coerceAtLeast(1f)
}
