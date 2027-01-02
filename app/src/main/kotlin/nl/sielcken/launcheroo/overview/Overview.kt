package nl.sielcken.launcheroo.overview

import android.annotation.SuppressLint
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.WindowInsets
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
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.ui.LauncherooTheme
import nl.sielcken.launcheroo.ui.Panel
import nl.sielcken.launcheroo.ui.Spring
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
    private val spring: Spring = Spring(this, ::moveTo)
    private var isUp = false
    private var openedUp = false

    /** How far the overview was open when a pinch started, or null without a pinch. */
    private var pinchedFrom: Float? = null

    // Where the top of the sheet, which is the row of buttons, can rest.
    private val buttons = BUTTONS_DP * density
    private val upY get() = home.paddingTop + 8 * density - buttons
    private val lowY get() = home.height - home.paddingBottom - PEEK_DP * density - buttons
    private val closedY get() = home.height.toFloat()

    private val sheet: ComposeView = ComposeView(context).apply {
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
        show()
        openedUp = up
        performHapticFeedback(HapticFeedbackConstants.GESTURE_END)
        settle(if (up) upY else lowY)
    }

    private fun show() {
        spring.stop()
        isOpen = true
        openedUp = false
        query = ""
        timesOpened++
        home.inOverview = true
        val height = (home.height - upY).toInt()
        if (sheet.layoutParams.height != height) sheet.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, height)
        if (visibility != VISIBLE) moveTo(closedY)
        visibility = VISIBLE
        panelChanged()
    }

    /** The pages keep their size between the fingers. [scale] compares the fingers to where they started. */
    fun pinch(scale: Float) {
        val from = pinchedFrom ?: run {
            if (!isOpen && scale >= 1f) return // There is nothing to close.
            if (!isOpen) show()
            spring.stop()
            progress.also { pinchedFrom = it }
        }
        val smallest = home.overviewScale(lowY)
        val size = (1 - (1 - smallest) * from) * scale
        val wanted = ((1 - size) / (1 - smallest)).coerceIn(0f, 1f)
        moveTo(closedY + (lowY - closedY) * wanted)
    }

    fun endPinch() {
        val from = pinchedFrom ?: return
        pinchedFrom = null
        val wasOpen = from > 0.5f
        if (progress < if (wasOpen) 1 - PINCH_TURN else PINCH_TURN) return close()
        if (!wasOpen) performHapticFeedback(HapticFeedbackConstants.GESTURE_END)
        settle(lowY)
    }

    fun close(animate: Boolean = true) {
        if (!isOpen && visibility != VISIBLE) return
        isOpen = false
        pinchedFrom = null
        home.inOverview = false
        panelChanged()
        settle(closedY, animate)
    }

    /** Leaves the search first, then the widgets, then the overview. */
    fun back(): Unit = when {
        query.isNotEmpty() -> query = ""
        isUp && !openedUp -> settle(lowY)
        else -> close()
    }

    fun dragBy(dy: Float) {
        if (!isOpen) return
        spring.stop()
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
        isUp = target == upY
        if (!isUp) {
            sheet.clearFocus()
            windowInsetsController?.hide(WindowInsets.Type.ime())
        }
        spring.start(sheet.translationY, target, velocityY, animate) { if (!isOpen) visibility = INVISIBLE }
    }

    private val progress get() = ((closedY - sheet.translationY) / (closedY - lowY)).coerceIn(0f, 1f)

    private fun moveTo(y: Float) {
        sheet.translationY = y
        raised = ((lowY - y) / (lowY - upY)).coerceIn(0f, 1f)
        home.setOverview(progress, lowY)
        onProgress(progress)
    }

    /** Scrolling the list first pulls the sheet up, and at the top of the list pulls it down. */
    private val sheetScroll: NestedScrollConnection = object : NestedScrollConnection {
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

        /** How much of a pinch is enough to open or close. */
        const val PINCH_TURN = 0.3f
    }
}
