package nl.sielcken.launcheroo.drawer

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Outline
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import kotlin.math.abs
import kotlin.math.pow
import kotlinx.coroutines.flow.StateFlow
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.data.LaunchHistory
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.settings.Settings
import nl.sielcken.launcheroo.ui.LaunchFromView
import nl.sielcken.launcheroo.ui.LauncherooTheme
import nl.sielcken.launcheroo.ui.Panel
import nl.sielcken.launcheroo.ui.PanelColor
import nl.sielcken.launcheroo.ui.panelChanged

/** The app drawer: a full-screen sheet that follows the finger while it opens and closes. */
@SuppressLint("ViewConstructor")
class DrawerSheet(
    context: Context,
    apps: StateFlow<List<App>?>,
    history: StateFlow<LaunchHistory>,
    icons: IconStore,
    settings: StateFlow<Settings>,
    layout: StateFlow<HomeLayout?>,
    /** How far the drawer is open, from 0 to 1. */
    private val onProgress: (Float) -> Unit,
    onLaunch: LaunchFromView,
    onLongPress: LaunchFromView,
    onOpenFolder: (Long, Rect) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) : FrameLayout(context), Panel {

    private val flingVelocity = FLING_DP_PER_SECOND * resources.displayMetrics.density
    private val openVelocity = OPEN_DP_PER_SECOND * resources.displayMetrics.density
    private val content = ComposeView(context)
    private var animator: ValueAnimator? = null

    override var isOpen = false
        private set

    init {
        visibility = INVISIBLE
        accessibilityPaneTitle = context.getString(R.string.action_drawer)
        isClickable = true // Touches never reach the home screen behind it.
        setBackgroundColor(PanelColor.toArgb())
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            /** Only the top corners are round. */
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height + corner.toInt(), corner)
        }
        addView(
            content.apply {
                setContent {
                    val columns = settings.collectAsState().value.drawerColumns
                    // Suggestions use one moment in time, so icons do not move while an app starts.
                    val shownHistory = remember(timesOpened) { history.value }
                    LauncherooTheme {
                        DrawerContent(
                            apps, shownHistory, layout, icons, columns, grid, { appsAlpha }, onLaunch, onLongPress,
                            onOpenFolder, onSearch, onSettings,
                        )
                    }
                }
            },
        )
    }

    fun open() = settle(open = true)

    fun close(animate: Boolean = true) = settle(open = false, animate = animate)

    /** Starts following the finger from the bottom of the screen. */
    fun startDrag() {
        animator?.cancel()
        if (visibility != VISIBLE) {
            timesOpened++
            moveTo(height.toFloat())
            visibility = VISIBLE
        }
    }

    fun dragBy(dy: Float) {
        animator?.cancel()
        moveTo((translationY + dy).coerceIn(0f, height.toFloat()))
    }

    private val grid = LazyGridState()
    private var timesOpened by mutableIntStateOf(0)
    private var appsAlpha by mutableFloatStateOf(0f)
    private var corner = 0f

    /** The sheet has round corners until it is at the top. The apps fade in while it comes up. */
    private fun moveTo(y: Float) {
        translationY = y
        val progress = if (height > 0) 1 - y / height else 0f
        alpha = (progress * 8).coerceAtMost(1f)
        appsAlpha = ((progress - 0.1f) / 0.35f).coerceIn(0f, 1f)
        val round = CORNER_DP * resources.displayMetrics.density * ((1 - progress) * 10).coerceIn(0f, 1f)
        if (round != corner) {
            corner = round
            invalidateOutline()
        }
        onProgress(progress)
    }

    fun endDrag(velocityY: Float) = settle(
        open = when {
            velocityY < -openVelocity -> true
            velocityY > flingVelocity -> false
            // Pulling the open drawer down needs less than opening it.
            isOpen -> translationY < height * 0.25f
            else -> translationY < height * 0.7f
        },
        velocityY = velocityY,
    )

    private fun settle(open: Boolean, animate: Boolean = true, velocityY: Float = 0f) {
        if (!open && visibility != VISIBLE) return // It is closed already.
        animator?.cancel()
        if (open && visibility != VISIBLE) startDrag()
        if (open && !isOpen) performHapticFeedback(HapticFeedbackConstants.GESTURE_END)
        isOpen = open
        panelChanged()
        val target = if (open) 0f else height.toFloat()
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            finish(target)
            return
        }
        val distance = abs(target - translationY)
        // A cubic curve starts at three times its average speed, so the drawer leaves the finger at the same speed.
        val matchingFinger = if (abs(velocityY) > flingVelocity) (3000 * distance / abs(velocityY)).toLong() else OPEN_MS
        animator = ValueAnimator.ofFloat(translationY, target).apply {
            duration = when {
                open -> matchingFinger.coerceIn(FASTEST_OPEN_MS, SLOWEST_MS)
                velocityY == 0f -> CLOSE_MS
                else -> matchingFinger.coerceIn(FASTEST_CLOSE_MS, SLOWEST_MS)
            }
            interpolator = if (velocityY == 0f && !open) CLOSE_CURVE else EASE_OUT
            addUpdateListener {
                val value = it.animatedValue as Float
                moveTo(value)
                if (value == target) finish(target)
            }
            start()
        }
    }

    private fun finish(target: Float) {
        moveTo(target)
        if (isOpen) return
        visibility = INVISIBLE
        grid.requestScrollToItem(0)
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocityTracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var mayPull = false
    private var pulling = false

    /**
     * Pulling down moves the whole drawer, when the list was at its top as the finger landed. Touching a drawer that
     * is still moving catches it. This uses places on the screen, because the drawer moves below the finger.
     */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                lastY = event.rawY
                pulling = animator?.isRunning == true
                if (pulling) animator?.cancel()
                val onScroller = event.x > width - SCROLLER_DP * resources.displayMetrics.density
                mayPull = !grid.canScrollBackward && !onScroller
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()
            }

            MotionEvent.ACTION_MOVE -> detectPull(event)
        }
        trackVelocity(event)
        return pulling
    }

    private fun detectPull(event: MotionEvent) {
        val dy = event.rawY - downY
        if (pulling || !mayPull || dy < touchSlop || dy < abs(event.rawX - downX)) return
        pulling = true
        lastY = event.rawY
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) return true // onInterceptTouchEvent had it already.
        trackVelocity(event)
        // Also pulls from a spot where nothing else wants the touch.
        if (event.actionMasked == MotionEvent.ACTION_MOVE) detectPull(event)
        if (!pulling) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                dragBy(event.rawY - lastY)
                lastY = event.rawY
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.computeCurrentVelocity(1000)
                endDrag(velocityTracker?.yVelocity ?: 0f)
                pulling = false
            }
        }
        return true
    }

    private fun trackVelocity(event: MotionEvent) {
        val onScreen = MotionEvent.obtain(event)
        onScreen.offsetLocation(event.rawX - event.x, event.rawY - event.y)
        velocityTracker?.addMovement(onScreen)
        onScreen.recycle()
    }

    private companion object {
        const val CORNER_DP = 28f

        /** The bar at the right edge that jumps through the alphabet. */
        const val SCROLLER_DP = 24f

        // Measured in Nova Launcher.
        const val FLING_DP_PER_SECOND = 1150f

        /** Lower than in Nova, so a calm swipe with one thumb is enough. */
        const val OPEN_DP_PER_SECOND = 550f
        const val OPEN_MS = 300L
        const val FASTEST_OPEN_MS = 240L
        const val FASTEST_CLOSE_MS = 80L
        const val SLOWEST_MS = 500L
        const val CLOSE_MS = 320L
        val EASE_OUT = Interpolator { t -> 1 - (1 - t).pow(3) }
        val CLOSE_CURVE = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    }
}
