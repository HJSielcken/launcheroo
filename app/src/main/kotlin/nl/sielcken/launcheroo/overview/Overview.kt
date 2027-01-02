package nl.sielcken.launcheroo.overview

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.ui.LauncherooTheme
import nl.sielcken.launcheroo.ui.Panel
import nl.sielcken.launcheroo.ui.panelChanged

/**
 * What a pinch on home shows: the pages made smaller, two buttons, and below those a sheet with every
 * widget that can be pulled up. Touches outside the sheet go to [home], which moves between its pages.
 */
@SuppressLint("ViewConstructor")
class Overview(
    context: Context,
    private val home: HomeView,
    /** Columns and rows a widget will take. */
    cellsOf: (AppWidgetProviderInfo) -> Pair<Int, Int>,
    /** How far the overview is open, from 0 to 1. */
    private val onProgress: (Float) -> Unit,
    onWidget: (AppWidgetProviderInfo) -> Unit,
    onWallpaper: () -> Unit,
    onSettings: () -> Unit,
) : FrameLayout(context), Panel {

    override var isOpen = false
        private set

    private val density = resources.displayMetrics.density
    private val flingVelocity = FLING_DP_PER_SECOND * density
    private var timesOpened by mutableIntStateOf(0)
    private var query by mutableStateOf("")

    /** How far the sheet is up, from 0 to 1. */
    private var raised by mutableFloatStateOf(0f)
    private var animator: ValueAnimator? = null
    private var isUp = false
    private var openedUp = false

    // Where the top of the sheet, which is the row of buttons, can rest.
    private val buttons = BUTTONS_DP * density
    private val upY get() = home.paddingTop + 8 * density - buttons
    private val lowY get() = home.height - home.paddingBottom - PEEK_DP * density - buttons
    private val closedY get() = home.height.toFloat()

    private val sheet = ComposeView(context).apply {
        setContent {
            LauncherooTheme {
                OverviewSheet(
                    timesOpened, query, { query = it }, cellsOf, { raised }, sheetScroll, ::dragBy, ::endDrag,
                    onSearching = { settle(upY) }, onWidget, onWallpaper, onSettings,
                )
            }
        }
    }

    init {
        visibility = INVISIBLE
        accessibilityPaneTitle = context.getString(R.string.widgets)
        addView(sheet)
    }

    /** [up] shows the widgets right away. */
    fun open(up: Boolean = false) {
        if (isOpen) return
        isOpen = true
        openedUp = up
        query = ""
        timesOpened++
        home.inOverview = true
        val height = (home.height - upY).toInt()
        if (sheet.layoutParams.height != height) sheet.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, height)
        if (visibility != VISIBLE) moveTo(closedY)
        visibility = VISIBLE
        panelChanged()
        performHapticFeedback(HapticFeedbackConstants.GESTURE_END)
        settle(if (up) upY else lowY)
    }

    fun close(animate: Boolean = true) {
        if (!isOpen && visibility != VISIBLE) return
        isOpen = false
        home.inOverview = false
        panelChanged()
        settle(closedY, animate)
    }

    /** Leaves the search first, then the widgets, then the overview. */
    fun back() = when {
        query.isNotEmpty() -> query = ""
        isUp && !openedUp -> settle(lowY)
        else -> close()
    }

    fun dragBy(dy: Float) {
        if (!isOpen) return
        animator?.cancel()
        moveTo((sheet.translationY + dy).coerceIn(upY, lowY))
    }

    fun endDrag(velocityY: Float) {
        if (!isOpen) return
        val up = when {
            velocityY < -flingVelocity -> true
            velocityY > flingVelocity -> false
            else -> sheet.translationY < (upY + lowY) / 2
        }
        settle(if (up) upY else lowY, velocityY = velocityY)
    }

    private fun settle(target: Float, animate: Boolean = true, velocityY: Float = 0f) {
        animator?.cancel()
        isUp = target == upY
        if (!isUp) {
            sheet.clearFocus()
            windowInsetsController?.hide(WindowInsets.Type.ime())
        }
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) return finish(target)
        // This curve starts at twice its average speed, so the sheet leaves the finger at the same speed.
        val distance = abs(target - sheet.translationY)
        animator = ValueAnimator.ofFloat(sheet.translationY, target).apply {
            duration = if (abs(velocityY) < flingVelocity) SETTLE_MS
            else (2000 * distance / abs(velocityY)).toLong().coerceIn(FASTEST_MS, SETTLE_MS)
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val value = it.animatedValue as Float
                if (value == target) finish(target) else moveTo(value)
            }
            start()
        }
    }

    private fun finish(target: Float) {
        moveTo(target)
        if (!isOpen) visibility = INVISIBLE
    }

    private fun moveTo(y: Float) {
        sheet.translationY = y
        val progress = ((closedY - y) / (closedY - lowY)).coerceIn(0f, 1f)
        raised = ((lowY - y) / (lowY - upY)).coerceIn(0f, 1f)
        home.setOverview(progress, lowY)
        onProgress(progress)
    }

    /** Scrolling the list first pulls the sheet up, and at the top of the list pulls it down. */
    private val sheetScroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f || sheet.translationY <= upY) return Offset.Zero
            val before = sheet.translationY
            dragBy(available.y)
            return Offset(0f, sheet.translationY - before)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            dragBy(available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (sheet.translationY <= upY) return Velocity.Zero
            endDrag(available.y)
            return available
        }
    }

    private companion object {
        const val PEEK_DP = 128f
        const val FLING_DP_PER_SECOND = 550f
        const val SETTLE_MS = 300L
        const val FASTEST_MS = 120L
    }
}
