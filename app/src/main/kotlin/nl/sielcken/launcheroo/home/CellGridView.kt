package nl.sielcken.launcheroo.home

import android.content.Context
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup

/** Places children on a grid with no padding or gaps. Used for home pages, the dock and the feed. */
open class CellGridView(context: Context, grid: GridSize) : ViewGroup(context) {

    var grid = grid
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    /** The height that the rows of [grid] share, when this view is [height] high. */
    protected open fun rowsHeightFor(height: Int) = height

    /** The height to take when the parent offers [available]. */
    protected open fun heightFor(available: Int) = available

    /** The first row below all children. */
    protected val bottomRow get() = (0 until childCount).maxOfOrNull {
        val area = (getChildAt(it).layoutParams as CellParams).area
        area.y + area.height
    } ?: 0

    private class CellParams(val area: CellArea) : LayoutParams(MATCH_PARENT, MATCH_PARENT)

    /** Adds [view], or moves it when it is already here. */
    fun place(view: View, area: CellArea) {
        if (view.parent !== this) {
            (view.parent as? ViewGroup)?.removeView(view)
            addView(view, CellParams(area))
        } else if ((view.layoutParams as CellParams).area != area) {
            view.layoutParams = CellParams(area)
        }
    }

    /** Where [area] is, in pixels. */
    fun boundsOf(area: CellArea) = Rect(
        gridLine(area.x, grid.unitsX, width),
        gridLine(area.y, grid.unitsY, rowsHeightFor(height)),
        gridLine(area.x + area.width, grid.unitsX, width),
        gridLine(area.y + area.height, grid.unitsY, rowsHeightFor(height)),
    )

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = heightFor(MeasureSpec.getSize(heightMeasureSpec))
        setMeasuredDimension(width, height)
        forEachItem(width, rowsHeightFor(height)) { child, left, top, right, bottom ->
            child.measure(
                MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) =
        forEachItem(r - l, rowsHeightFor(b - t)) { child, left, top, right, bottom -> child.layout(left, top, right, bottom) }

    private inline fun forEachItem(width: Int, height: Int, action: (View, Int, Int, Int, Int) -> Unit) {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val area = (child.layoutParams as CellParams).area
            action(
                child,
                gridLine(area.x, grid.unitsX, width),
                gridLine(area.y, grid.unitsY, height),
                gridLine(area.x + area.width, grid.unitsX, width),
                gridLine(area.y + area.height, grid.unitsY, height),
            )
        }
    }

    override fun shouldDelayChildPressedState() = false
}
