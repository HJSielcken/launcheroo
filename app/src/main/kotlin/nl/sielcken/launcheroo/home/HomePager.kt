package nl.sielcken.launcheroo.home

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.pow

/** Full-width pages side by side. The page follows the finger and settles on the nearest one. */
@SuppressLint("ViewConstructor")
class HomePager(context: Context, private val onScrolled: (Float) -> Unit) : ViewGroup(context) {

    private val scroller = OverScroller(context, { t -> 1 - (1 - t).pow(5) })
    private val touchSlop = ViewConfiguration.get(context).scaledPagingTouchSlop
    private val flingVelocity = FLING_DP_PER_SECOND * resources.displayMetrics.density
    private var velocityTracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var startPage = 0
    private var dragging = false

    var currentPage = 0
        private set

    private val maxScroll get() = (childCount - 1).coerceAtLeast(0) * width

    fun goToPage(page: Int, animate: Boolean = true) {
        currentPage = page.coerceIn(0, (childCount - 1).coerceAtLeast(0))
        updateAccessibility()
        val target = currentPage * width
        scroller.forceFinished(true)
        if (animate && ValueAnimator.areAnimatorsEnabled() && target != scrollX) {
            scroller.startScroll(scrollX, 0, target - scrollX, 0, SETTLE_MS)
            postInvalidateOnAnimation()
        } else {
            scrollTo(target, 0)
        }
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            postInvalidateOnAnimation()
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (width > 0) onScrolled(l.toFloat() / width)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        track(event)
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) track(event) // onInterceptTouchEvent had it already.
        return true
    }

    private fun track(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                startPage = currentPage
                // Touching a page that is still settling catches it. When it is nearly there, the touch is for the page.
                dragging = !scroller.isFinished && abs(scroller.finalX - scrollX) > width * NEARLY_SETTLED
                if (dragging) scroller.forceFinished(true)
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dx = event.x - downX
                if (!dragging && abs(dx) > touchSlop && abs(dx) > abs(event.y - downY)) {
                    dragging = true
                    scroller.forceFinished(true)
                    lastX = event.x
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    scrollTo((scrollX + lastX - event.x).toInt().coerceIn(0, maxScroll), 0)
                    lastX = event.x
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) settle(cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL)
                dragging = false
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
    }

    private fun settle(cancelled: Boolean) {
        val velocity = velocityTracker?.takeUnless { cancelled }?.run {
            computeCurrentVelocity(1000)
            xVelocity
        } ?: 0f
        goToPage(pageAfterSwipe(scrollX, width, startPage, velocity, flingVelocity, childCount))
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        updateAccessibility()
    }

    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        if (currentPage >= childCount) goToPage(childCount - 1, animate = false)
    }

    /** Screen readers should only reach the page that is showing. */
    private fun updateAccessibility() {
        for (i in 0 until childCount) {
            getChildAt(i).importantForAccessibility =
                if (i == currentPage) IMPORTANT_FOR_ACCESSIBILITY_AUTO
                else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        val childWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        val childHeight = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(childWidth, childHeight)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        for (i in 0 until childCount) getChildAt(i).layout(i * width, 0, (i + 1) * width, b - t)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        scroller.forceFinished(true)
        scrollTo(currentPage * w, 0)
    }

    private companion object {
        const val NEARLY_SETTLED = 0.1f
        const val SETTLE_MS = 560
        const val FLING_DP_PER_SECOND = 550f
    }
}
