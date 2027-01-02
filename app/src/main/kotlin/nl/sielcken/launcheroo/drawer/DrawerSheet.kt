package nl.sielcken.launcheroo.drawer

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Velocity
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
    onLongPress: (App) -> Unit,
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
        addView(
            content.apply {
                setContent {
                    val columns = settings.collectAsState().value.drawerColumns
                    DrawerContent(
                        apps, history, layout, icons, columns, onLaunch, onLongPress, onOpenFolder, onSearch, onSettings,
                        pullToClose,
                    )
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
            moveTo(height.toFloat())
            visibility = VISIBLE
        }
    }

    fun dragBy(dy: Float) {
        animator?.cancel()
        moveTo((translationY + dy).coerceIn(0f, height.toFloat()))
    }

    /** The background fades in while it starts to come up; the apps follow from about halfway. */
    private fun moveTo(y: Float) {
        translationY = y
        val progress = if (height > 0) 1 - y / height else 0f
        alpha = (progress * 2.5f).coerceAtMost(1f)
        content.alpha = ((progress - 0.35f) * 3).coerceIn(0f, 1f)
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
        if (!isOpen) visibility = INVISIBLE
    }

    /** Pulling down at the top of the list drags the whole drawer down. */
    private val pullToClose = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || translationY <= 0f || available.y >= 0f) return Offset.Zero
            val before = translationY
            dragBy(available.y)
            return Offset(0f, translationY - before)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            dragBy(available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (translationY <= 0f) return Velocity.Zero
            endDrag(available.y)
            return available
        }
    }

    private companion object {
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
