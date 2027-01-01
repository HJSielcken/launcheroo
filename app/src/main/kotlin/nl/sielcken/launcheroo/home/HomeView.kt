package nl.sielcken.launcheroo.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.apps.App
import kotlin.math.roundToInt

class HomeApp(val app: App, val icon: Bitmap)

/** The home pages above the dock, drawn straight on the wallpaper. */
@SuppressLint("ViewConstructor")
class HomeView(
    context: Context,
    private val settings: HomeSettings,
    private val onScrolled: (Float) -> Unit,
    private val onLaunch: (App, View, Rect) -> Unit,
    private val onSwipe: SwipeHandler,
) : LinearLayout(context) {

    /** Decides what a vertical swipe does, and receives the finger's movement if it follows it. */
    interface SwipeHandler {
        fun onSwipeStart(action: SwipeAction): Boolean
        fun onSwipeMove(dy: Float)
        fun onSwipeEnd(velocityY: Float)
    }

    val iconSizePx = dp(BASE_ICON_DP * settings.iconScale)
    val grid = GridSize(settings.columns, settings.rows)

    private val indicator = PageIndicator(context, settings.pages)
    private val pages = List(settings.pages) { CellGridView(context, grid) }
    val pager = HomePager(context) {
        indicator.show(it)
        onScrolled(it)
    }.apply {
        id = R.id.home_pager
        pages.forEach(::addView)
    }
    private val dock = CellGridView(context, GridSize(settings.dockIcons, 1)).apply { id = R.id.dock }

    private val swipes = VerticalSwipes(
        context,
        object : VerticalSwipes.Listener {
            override fun onSwipeStart(downY: Float, up: Boolean) = onSwipe.onSwipeStart(
                when {
                    !up -> settings.swipeDown
                    downY >= dock.top -> settings.dockSwipeUp
                    else -> settings.swipeUp
                },
            )
            override fun onSwipeMove(dy: Float) = onSwipe.onSwipeMove(dy)
            override fun onSwipeEnd(velocityY: Float) = onSwipe.onSwipeEnd(velocityY)
        },
    )

    override fun onInterceptTouchEvent(event: MotionEvent) = swipes.onTouch(event)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        swipes.onTouch(event)
        return true
    }

    init {
        orientation = VERTICAL
        val workspace = FrameLayout(context).apply {
            addView(pager)
            addView(indicator, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(2f), Gravity.BOTTOM))
        }
        addView(workspace, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(dock, LayoutParams(LayoutParams.MATCH_PARENT, iconSizePx + 2 * dp(DOCK_PADDING_DP)))
    }

    fun show(layout: StarterLayout<HomeApp>) {
        pages.forEach { it.removeAllViews() }
        dock.removeAllViews()
        layout.home.forEach { (app, area) -> pages.first().addItem(iconView(app, settings.labelSizeSp), area) }
        layout.dock.forEachIndexed { index, app ->
            dock.addItem(iconView(app, labelSizeSp = null), CellArea(index * UNITS_PER_CELL, 0))
        }
    }

    private fun iconView(app: HomeApp, labelSizeSp: Float?): View =
        AppIconView(context, app.icon, app.app.label, labelSizeSp).apply {
            setOnClickListener { onLaunch(app.app, this, iconBounds) }
        }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        setPadding(bars.left, bars.top, bars.right, bars.bottom)
        return WindowInsets.CONSUMED
    }

    private fun dp(value: Float) = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val BASE_ICON_DP = 48f
        const val DOCK_PADDING_DP = 7f
    }
}
