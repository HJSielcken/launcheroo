package nl.sielcken.launcheroo.drag

import android.graphics.Bitmap
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.View
import nl.sielcken.launcheroo.home.DragSource
import nl.sielcken.launcheroo.home.DropTarget
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.home.HomeView
import nl.sielcken.launcheroo.home.WidgetItem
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

        /** The item is held against the right edge of the last page. Returns true when a new page is on its way. */
        fun onPageNeeded(): Boolean
    }

    /** Only widgets can go in the feed. */
    private val isWidget = (source as? DragSource.OnHome)?.let { actions.layout[it.id]?.item } is WidgetItem
    private val density = home.resources.displayMetrics.density
    private var target: DropTarget? = null
    private var edge = 0
    private var lastX = 0f
    private var lastY = 0f
    private val turnPage = object : Runnable {
        override fun run() {
            val page = home.pager.currentPage + edge
            if (page < 0 && !isWidget) return
            if (page == home.pager.pageCount && actions.onPageNeeded()) {
                home.postDelayed(this, NEW_PAGE_MS)
                return
            }
            home.pager.goToPage(page)
            updateTarget() // Letting go now drops on the new page.
            home.postDelayed(this, NEXT_PAGE_MS)
        }
    }

    /** -1 or 1 while the finger is near the top or bottom of the feed. */
    private var scroll = 0
    private val scrollFeed = object : Runnable {
        override fun run() {
            if (scroll == 0 || !home.pager.showsFeed) return
            home.feed.scrollBy(0, (scroll * SCROLL_STEP_DP * density).toInt())
            updateTarget()
            home.postOnAnimation(this)
        }
    }

    override fun onDragStart() {
        if (!isWidget && home.pager.showsFeed) home.pager.goToPage(0)
        origin?.visibility = View.INVISIBLE
        actions.onDragStart(source)
    }

    override fun onDragMove(x: Float, y: Float) {
        lastX = x
        lastY = y
        updateEdge(x)
        updateScroll(y)
        updateTarget()
    }

    private fun updateScroll(y: Float) {
        val margin = SCROLL_EDGE_DP * density
        val now = when {
            !isWidget || !home.pager.showsFeed -> 0
            y < home.paddingTop + margin -> -1
            y > home.dock.top - margin -> 1
            else -> 0
        }
        if (now == scroll) return
        scroll = now
        home.removeCallbacks(scrollFeed)
        if (now != 0) home.postOnAnimation(scrollFeed)
    }

    private fun updateTarget() {
        val found = dropTarget(actions.layout, home.grids, source, home.pointAt(lastX, lastY))
        layer.dropOutline = found?.let(::outline) // Also moves when the feed scrolls.
        if (found == target) return
        target = found
        if (found != null) home.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
    }

    private fun outline(target: DropTarget): RectF? {
        val bounds = home.boundsOf(target.page, target.area) ?: return null
        if (target is DropTarget.Feed && !bounds.intersect(home.boundsOf(home.pager))) return null
        return RectF(bounds).apply {
            // A smaller outline means "into a folder".
            if (target is DropTarget.Folder) inset(width() * 0.15f, height() * 0.15f)
        }
    }

    private fun updateEdge(x: Float) {
        val margin = EDGE_DP * density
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
        scroll = 0
        home.removeCallbacks(turnPage)
        home.removeCallbacks(scrollFeed)
    }

    private companion object {
        const val EDGE_DP = 20f
        const val SCROLL_EDGE_DP = 56f
        const val SCROLL_STEP_DP = 6f
        const val PAGE_TURN_MS = 600L
        const val NEW_PAGE_MS = 50L
        const val NEXT_PAGE_MS = 1200L
    }
}
