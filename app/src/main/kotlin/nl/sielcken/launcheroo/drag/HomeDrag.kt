package nl.sielcken.launcheroo.drag

import android.graphics.Bitmap
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.View
import nl.sielcken.launcheroo.home.DragSource
import nl.sielcken.launcheroo.home.DropTarget
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.home.dropTarget

/** Dragging something over the home screen until it is dropped in a cell. */
class HomeDrag(
    private val layer: DragLayer,
    private val home: HomeView,
    private val source: DragSource,
    override val image: Bitmap,
    private val origin: View?,
    private val actions: Actions,
) : DragLayer.Session {

    interface Actions {
        val layout: HomeLayout

        /** Close whatever covers the home screen. */
        fun onDragStart(source: DragSource)

        /** Returns false when the drop changed nothing. */
        fun onDropped(source: DragSource, target: DropTarget): Boolean
        fun onMenu(source: DragSource)

        /** The item is held against the right edge of the last page. */
        fun onPageNeeded()
    }

    private var target: DropTarget? = null
    private var edge = 0
    private var lastX = 0f
    private var lastY = 0f
    private val turnPage = object : Runnable {
        override fun run() {
            if (edge > 0 && home.pager.currentPage == home.pager.childCount - 1) actions.onPageNeeded()
            home.pager.goToPage(home.pager.currentPage + edge)
            updateTarget() // Letting go now drops on the new page.
            home.postDelayed(this, NEXT_PAGE_MS)
        }
    }

    override fun onDragStart() {
        origin?.visibility = View.INVISIBLE
        actions.onDragStart(source)
    }

    override fun onDragMove(x: Float, y: Float) {
        lastX = x
        lastY = y
        updateEdge(x)
        updateTarget()
    }

    private fun updateTarget() {
        val found = dropTarget(actions.layout, home.grids, source, home.pointAt(lastX, lastY))
        if (found == target) return
        target = found
        if (found != null) home.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        layer.dropOutline = found?.let(::outline)
    }

    private fun outline(target: DropTarget): RectF? {
        val grid = home.gridOf(target.page) ?: return null
        val bounds = grid.boundsOf(target.area)
        val container = home.boundsOf(if (grid === home.dock) home.dock else home.pager)
        bounds.offset(container.left, container.top)
        return RectF(bounds).apply {
            // A smaller outline means "into a folder".
            if (target is DropTarget.Folder) inset(width() * 0.15f, height() * 0.15f)
        }
    }

    private fun updateEdge(x: Float) {
        val margin = EDGE_DP * home.resources.displayMetrics.density
        val now = if (x < margin) -1 else if (x > home.width - margin) 1 else 0
        if (now == edge) return
        edge = now
        home.removeCallbacks(turnPage)
        if (now != 0) home.postDelayed(turnPage, PAGE_TURN_MS)
    }

    override fun onDrop(x: Float, y: Float) {
        stop()
        val place = target
        val changed = place != null && actions.onDropped(source, place)
        if (!changed) origin?.visibility = View.VISIBLE
    }

    override fun onReleasedInPlace() {
        stop()
        actions.onMenu(source)
    }

    override fun onCancel() {
        stop()
        origin?.visibility = View.VISIBLE
    }

    private fun stop() {
        edge = 0
        home.removeCallbacks(turnPage)
    }

    private companion object {
        const val EDGE_DP = 20f
        const val PAGE_TURN_MS = 600L
        const val NEXT_PAGE_MS = 1200L
    }
}
