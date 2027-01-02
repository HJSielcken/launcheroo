package nl.sielcken.launcheroo.home

import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import kotlin.math.abs

/** Recognises vertical swipes that start anywhere on home, including on top of an icon. */
class VerticalSwipes(context: Context, private val listener: Listener) {

    interface Listener {
        /** Whether something at this point, such as a list in a widget, handles vertical swipes itself. */
        fun isTakenAt(x: Float, y: Float): Boolean

        /** A vertical swipe was recognised. Return true to receive [onSwipeMove] and [onSwipeEnd]. */
        fun onSwipeStart(downX: Float, downY: Float, up: Boolean): Boolean
        fun onSwipeMove(dy: Float)
        fun onSwipeEnd(velocityY: Float)
    }

    /** Twice the usual distance, so a sloppy tap still opens an app. */
    private val swipeSlop = 2 * ViewConfiguration.get(context).scaledTouchSlop
    private var velocityTracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    var isSwiping = false
        private set
    private var following = false
    private var taken = false

    /** Feed every touch event. Returns true once the swipe belongs to this detector. */
    fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                isSwiping = false
                following = false
                taken = listener.isTakenAt(downX, downY)
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()
                velocityTracker?.addMovement(event)
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dy = event.y - downY
                if (!taken && !isSwiping && abs(dy) > swipeSlop && abs(dy) > abs(event.x - downX)) {
                    isSwiping = true
                    lastY = event.y
                    following = listener.onSwipeStart(downX, downY, up = dy < 0)
                } else if (following) {
                    listener.onSwipeMove(event.y - lastY)
                    lastY = event.y
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (following) {
                    velocityTracker?.computeCurrentVelocity(1000)
                    listener.onSwipeEnd(velocityTracker?.yVelocity ?: 0f)
                }
                following = false
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
        return isSwiping
    }
}
