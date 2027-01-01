package nl.sielcken.launcheroo.home

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import nl.sielcken.launcheroo.R
import kotlin.math.roundToInt

class HomeApp(val info: LauncherActivityInfo, val icon: Bitmap)

/** The home pages above the dock, drawn straight on the wallpaper. */
@SuppressLint("ViewConstructor")
class HomeView(
    context: Context,
    private val settings: HomeSettings,
    private val onScrolled: (Float) -> Unit,
    private val onLaunch: (LauncherActivityInfo, AppIconView) -> Unit,
) : LinearLayout(context) {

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
        AppIconView(context, app.icon, app.info.label, labelSizeSp).apply {
            setOnClickListener { onLaunch(app.info, this) }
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
