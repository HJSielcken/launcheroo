package nl.sielcken.launcheroo.drawer

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.flow.StateFlow
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.IconStore
import nl.sielcken.launcheroo.data.LaunchHistory
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.settings.Settings
import nl.sielcken.launcheroo.ui.LaunchFromView
import kotlin.math.abs

/** The app drawer: a full-screen sheet that follows the finger while it opens and closes. */
@SuppressLint("ViewConstructor")
class DrawerSheet(
    context: Context,
    apps: StateFlow<List<App>?>,
    history: StateFlow<LaunchHistory>,
    icons: IconStore,
    settings: StateFlow<Settings>,
    layout: StateFlow<HomeLayout?>,
    onLaunch: LaunchFromView,
    onLongPress: (App) -> Unit,
    onOpenFolder: (Long, Rect) -> Unit,
    onSearch: () -> Unit,
) : FrameLayout(context) {

    private val flingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity * 4
    private var animator: ValueAnimator? = null

    var isOpen = false
        private set

    init {
        visibility = INVISIBLE
        isClickable = true // Touches never reach the home screen behind it.
        addView(
            ComposeView(context).apply {
                setContent {
                    val columns = settings.collectAsState().value.drawerColumns
                    DrawerContent(
                        apps, history, layout, icons, columns, onLaunch, onLongPress, onOpenFolder, onSearch, pullToClose,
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
            translationY = height.toFloat()
            visibility = VISIBLE
        }
    }

    fun dragBy(dy: Float) {
        animator?.cancel()
        translationY = (translationY + dy).coerceIn(0f, height.toFloat())
    }

    fun endDrag(velocityY: Float) = settle(
        open = when {
            velocityY < -flingVelocity -> true
            velocityY > flingVelocity -> false
            // Without a fling, moving a quarter of the way is enough to change state.
            isOpen -> translationY < height * 0.25f
            else -> translationY < height * 0.75f
        },
        velocityY = velocityY,
    )

    private fun settle(open: Boolean, animate: Boolean = true, velocityY: Float = 0f) {
        animator?.cancel()
        if (open && visibility != VISIBLE) startDrag()
        if (open && !isOpen) performHapticFeedback(HapticFeedbackConstants.GESTURE_END)
        isOpen = open
        val target = if (open) 0f else height.toFloat()
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            finish(target)
            return
        }
        val distance = abs(target - translationY)
        val byVelocity = if (abs(velocityY) > flingVelocity) (distance / abs(velocityY) * 2000).toLong() else SETTLE_MS
        animator = ValueAnimator.ofFloat(translationY, target).apply {
            duration = byVelocity.coerceIn(80, SETTLE_MS)
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener {
                val value = it.animatedValue as Float
                translationY = value
                if (value == target) finish(target)
            }
            start()
        }
    }

    private fun finish(target: Float) {
        translationY = target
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
        const val SETTLE_MS = 250L
    }
}
