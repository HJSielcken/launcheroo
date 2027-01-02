package nl.sielcken.launcheroo.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import nl.sielcken.launcheroo.ui.Spring

/**
 * Full-width pages side by side. The page follows the finger and settles on the nearest one.
 * [feed] is page -1, left of the first page, so home pages keep their numbers and positions.
 */
@SuppressLint("ViewConstructor")
class HomePager(context: Context, private val feed: View, private val onScrolled: (Float) -> Unit) : ViewGroup(context) {

    private val spring = Spring(this, ::moveTo)

    /** Where the pages are. Kept apart from [getScrollX], which has no fractions. */
    private var position = 0f

    /** Where the finger wants the pages, which can be past the ends. */
    private var pulled = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledPagingTouchSlop
    private val flingVelocity = FLING_DP_PER_SECOND * resources.displayMetrics.density
    private var velocityTracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var startPage = 0

    /** Whether the page follows the finger. */
    var isDragging = false
        private set

    var currentPage = 0
        private set

    /** The number of home pages. The feed does not count. */
    val pageCount get() = childCount - 1
    val showsFeed get() = currentPage == FEED_PAGE

    private val firstScroll get() = (FEED_PAGE * width).toFloat()
    private val maxScroll get() = ((pageCount - 1).coerceAtLeast(0) * width).toFloat()

    /**
     * From 0, pages against each other, to 1: pages as separate cards, and one with a plus after the last page.
     * The part next to this view also shows when the parent does not clip it.
     */
    var spread = 0f
        set(value) {
            field = value
            spreadPages()
            invalidate()
        }
    private val density = resources.displayMetrics.density
    private val maxStretch = MAX_STRETCH_DP * density
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val plusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeCap = Paint.Cap.ROUND
    }

    init {
        addView(feed)
    }

    /** How far [page] is moved to make room between the pages. The page in the middle stays in place. */
    private fun gapBefore(page: Int) = if (width == 0) 0f else (page - scrollX.toFloat() / width) * GAP_DP * density * spread

    private fun spreadPages() {
        for (i in 0 until childCount) getChildAt(i).translationX = gapBefore(i - 1)
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (spread > 0) drawCard(canvas, child.left + child.translationX)
        return super.drawChild(canvas, child, drawingTime)
    }

    private fun drawCard(canvas: Canvas, left: Float) {
        cardPaint.alpha = (CARD_ALPHA * spread).toInt()
        val radius = CARD_RADIUS_DP * density
        canvas.drawRoundRect(left, 0f, left + width, height.toFloat(), radius, radius, cardPaint)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (spread == 0f) return
        val left = pageCount * width + gapBefore(pageCount)
        val visibleRight = scrollX + width / 2f + width / 2f / scaleX
        if (left >= visibleRight) return
        drawCard(canvas, left)
        // In the middle of the part that is on screen.
        val x = (left + min(left + width, visibleRight)) / 2
        val y = height / 2f
        val arm = PLUS_DP * density
        plusPaint.alpha = (255 * spread).toInt()
        plusPaint.strokeWidth = 3 * density
        canvas.drawLine(x - arm, y, x + arm, y, plusPaint)
        canvas.drawLine(x, y - arm, x, y + arm, plusPaint)
    }

    fun pageAt(page: Int): View? = getChildAt(page + 1)

    /** [velocity] is how fast the pages already move, in pixels per second. */
    fun goToPage(page: Int, animate: Boolean = true, velocity: Float = 0f) {
        currentPage = page.coerceIn(FEED_PAGE, (pageCount - 1).coerceAtLeast(0))
        updateAccessibility()
        spring.start(position, target, velocity, animate) {}
    }

    private val target get() = (currentPage * width).toFloat()

    private fun moveTo(x: Float) {
        position = x
        scrollTo(x.roundToInt(), 0)
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (spread > 0) spreadPages()
        if (width > 0) onScrolled(l.toFloat() / width)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        track(event)
        return isDragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) track(event) // onInterceptTouchEvent had it already.
        return true
    }

    /** Follows a swipe. Call this with every touch event when this view does not get them itself. */
    fun track(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                startPage = currentPage
                // Touching a page that is still settling catches it. When it is nearly there, the touch is for the page.
                isDragging = abs(target - position) > width * NEARLY_SETTLED
                if (isDragging) catchPages()
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dx = event.x - downX
                if (!isDragging && abs(dx) > touchSlop && abs(dx) > abs(event.y - downY)) {
                    isDragging = true
                    catchPages()
                    lastX = event.x
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                if (isDragging) {
                    pulled += lastX - event.x
                    moveTo(stretch(pulled, firstScroll, maxScroll, maxStretch))
                    lastX = event.x
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDragging) settle(cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL)
                isDragging = false
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
    }

    private fun catchPages() {
        spring.stop()
        pulled = unstretch(position, firstScroll, maxScroll, maxStretch)
    }

    private fun settle(cancelled: Boolean) {
        val velocity = velocityTracker?.takeUnless { cancelled }?.run {
            computeCurrentVelocity(1000)
            xVelocity
        } ?: 0f
        val page = pageAfterSwipe(position.roundToInt(), width, startPage, velocity, flingVelocity, pageCount, FEED_PAGE)
        goToPage(page, velocity = -velocity)
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        updateAccessibility()
    }

    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        if (currentPage >= pageCount) goToPage(pageCount - 1, animate = false)
    }

    /** Screen readers should only reach the page that is showing. */
    private fun updateAccessibility() {
        for (i in 0 until childCount) {
            getChildAt(i).importantForAccessibility =
                if (i == currentPage + 1) IMPORTANT_FOR_ACCESSIBILITY_AUTO
                else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
    }

    /** Icons react to a touch at once. */
    override fun shouldDelayChildPressedState() = false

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
        for (i in 0 until childCount) getChildAt(i).layout((i - 1) * width, 0, i * width, b - t)
        if (spread > 0) spreadPages()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        spring.stop()
        moveTo((currentPage * w).toFloat())
    }

    companion object {
        private const val FEED_PAGE = -1
        private const val NEARLY_SETTLED = 0.1f
        private const val MAX_STRETCH_DP = 56f
        const val FLING_DP_PER_SECOND = 550f
        const val GAP_DP = 12f
        const val CARD_RADIUS_DP = 16f
        const val CARD_ALPHA = 28
        const val PLUS_DP = 12f
    }
}
