package nl.sielcken.launcheroo.home

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.settings.Settings
import nl.sielcken.launcheroo.widget.WidgetView

/** How an item looks right now. Items that compare equal keep their view. */
data class ItemLook(val placed: PlacedItem, val icon: Bitmap?, val label: String)

/** The home pages above the dock, drawn straight on the wallpaper. */
@SuppressLint("ViewConstructor")
class HomeView(
    context: Context,
    settings: Settings,
    private val listener: Listener,
) : LinearLayout(context) {

    interface Listener {
        fun onPageScrolled(position: Float)
        fun onItemClick(item: PlacedItem, view: AppIconView)
        fun onItemLongClick(item: PlacedItem, view: View)
        fun onEmptyLongClick()
        fun onAddWidget()
        fun createWidgetView(item: PlacedItem, widget: WidgetItem): View

        /** A vertical swipe that started on [item], or on an empty spot. Return true to follow the finger. */
        fun onSwipeStart(item: PlacedItem?, view: View?, up: Boolean, onDock: Boolean): Boolean
        fun onSwipeMove(dy: Float)
        fun onSwipeEnd(velocityY: Float)

        /** Two fingers move towards each other, below 1, or apart, above 1. */
        fun onPinch(scale: Float)
        fun onPinchEnd()

        /** A tap on the page in the middle of the overview. */
        fun onOverviewTap()
        fun onAddPage()
    }

    var settings = settings
        private set
    val iconSizePx get() = dp(BASE_ICON_DP * settings.iconPercent / 100)
    val grids get() = HomeGrids(GridSize(settings.columns, settings.rows), GridSize(settings.dockIcons, 1))

    private val indicator = PageIndicator(context)
    val feed = FeedView(context, grids.page) { listener.onAddWidget() }.apply { id = R.id.feed }
    val pager = HomePager(context, feed) {
        indicator.show(it)
        listener.onPageScrolled(it)
    }.apply { id = R.id.home_pager }
    val dock = CellGridView(context, grids.dock).apply { id = R.id.dock }

    /** What the page that is showing is called in the layout. */
    val currentPage get() = if (pager.showsFeed) FEED else pager.currentPage

    private class Shown(val look: ItemLook, val view: View)

    private val shown = HashMap<Long, Shown>()

    private val swipes = VerticalSwipes(
        context,
        object : VerticalSwipes.Listener {
            override fun onSwipeStart(downX: Float, downY: Float, up: Boolean): Boolean {
                val item = itemAt(downX, downY)
                return listener.onSwipeStart(item?.look?.placed, item?.view, up, onDock = downY >= dock.top - dp(DOCK_SWIPE_MARGIN_DP))
            }

            override fun isTakenAt(x: Float, y: Float): Boolean {
                if (inOverview) return false
                if (pageAt(y) == FEED) return true
                val widget = itemAt(x, y)?.view as? WidgetView ?: return false
                val bounds = boundsOf(widget)
                return widget.hasListAt(x.toInt() - bounds.left, y.toInt() - bounds.top)
            }

            override fun onSwipeMove(dy: Float) = listener.onSwipeMove(dy)
            override fun onSwipeEnd(velocityY: Float) = listener.onSwipeEnd(velocityY)
        },
    )

    init {
        orientation = VERTICAL
        val workspace = FrameLayout(context).apply {
            clipChildren = false // In the overview, the pages next to the small one show too.
            addView(pager)
            addView(indicator, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(2f), Gravity.BOTTOM))
        }
        addView(workspace, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(dock, LayoutParams(LayoutParams.MATCH_PARENT, dockHeight))
    }

    private fun itemAt(x: Float, y: Float): Shown? = shown.values.find {
        it.look.placed.page == pageAt(y) && boundsOf(it.view).contains(x.toInt(), y.toInt())
    }

    private fun pageAt(y: Float) = if (y >= dock.top) DOCK else currentPage

    /** Call [show] afterwards with icons of the new size. */
    fun change(settings: Settings) {
        val labelsChanged = this.settings.homeLabels != settings.homeLabels
        this.settings = settings
        for (page in 0 until pager.pageCount) gridOf(page)?.grid = grids.page
        feed.grid.grid = grids.page
        dock.grid = grids.dock
        dock.layoutParams.height = dockHeight
        dock.requestLayout()
        if (labelsChanged) {
            shown.values.filter { it.view is AppIconView }.forEach {
                remove(it.view)
                shown.remove(it.look.placed.id)
            }
        }
    }

    private val dockHeight get() = iconSizePx + 2 * dp(DOCK_PADDING_DP)

    /** Shows [looks], changing only the views that are different from what is on screen. */
    fun show(pages: Int, looks: List<ItemLook>) {
        indicator.pageCount = pages
        while (pager.pageCount < pages) pager.addView(CellGridView(context, grids.page))
        while (pager.pageCount > pages) pager.removeViewAt(pager.childCount - 1)

        val ids = looks.mapTo(HashSet()) { it.placed.id }
        val before = shown.size
        shown.entries.removeIf { (id, item) -> (id !in ids).also { if (it) leave(item.view) } }
        for (look in looks) {
            val page = gridOf(look.placed.page) ?: continue
            val current = shown[look.placed.id]
            val sameLook = current != null && current.look.icon === look.icon && current.look.label == look.label &&
                current.look.placed.item == look.placed.item && (current.look.placed.page == DOCK) == (look.placed.page == DOCK)
            val view = if (sameLook) current.view else createView(look).also { current?.let { old -> remove(old.view) } }
            shown[look.placed.id] = Shown(look, view)
            view.visibility = if (look.placed.id == hidden) INVISIBLE else VISIBLE
            page.place(view, look.placed.area)
            if (revealInFeed && current == null && look.placed.page == FEED) {
                revealInFeed = false
                feed.reveal(view)
            }
            val from = current?.look?.placed
            val moved = from != null && (from.page != look.placed.page || from.area != look.placed.area)
            val wait = waiting
            when {
                wait != null && wait.view == null && if (wait.id == null) current == null else wait.id == look.placed.id && moved -> {
                    wait.view = view
                    view.visibility = VISIBLE
                    // The name can be there before the icon arrives.
                    if (view is AppIconView) view.hidesIcon = true else view.alpha = 0f
                }
                moved && from.page == look.placed.page && from.area.width == look.placed.area.width &&
                    from.area.height == look.placed.area.height ->
                    slide(view, page.boundsOf(from.area), page.boundsOf(look.placed.area))
                from == null && before in 1..looks.size && looks.size - before <= 2 -> enter(view)
            }
        }
        waiting?.takeIf { it.view != null }?.let { it.onShown?.let { done -> finishLanding(it, done) } }
    }

    /** A dragged item that is about to get its place here. [id] is null when it is new on home. */
    private class Waiting(val id: Long?) {
        var view: View? = null
        var onShown: (() -> Unit)? = null
    }

    private var waiting: Waiting? = null

    /** The item that is being dragged. */
    private var hidden: Long? = null

    fun hide(id: Long) {
        hidden = id
        viewOf(id)?.visibility = INVISIBLE
    }

    fun unhide() {
        hidden?.let { viewOf(it)?.visibility = VISIBLE }
        hidden = null
    }

    /** The next [show] has the dropped item in its new place, which stays empty until [land]. */
    fun expect(id: Long?) {
        waiting = Waiting(id)
    }

    fun expectNothing() {
        waiting = null
    }

    /** The image of the dropped item arrived. Calls [done] once the item itself can take its place. */
    fun land(done: () -> Unit) {
        hidden = null
        val wait = waiting ?: return done()
        if (wait.view != null) return finishLanding(wait, done)
        wait.onShown = done
        postDelayed({ if (waiting === wait) finishLanding(wait, done) }, LONGEST_WAIT_MS)
    }

    private fun finishLanding(wait: Waiting, done: () -> Unit) {
        waiting = null
        val view = wait.view ?: wait.id?.let(::viewOf)
        view?.visibility = VISIBLE
        view?.alpha = 1f
        if (view is AppIconView) {
            view.hidesIcon = false
            hop(view)
        }
        done()
    }

    private fun slide(view: View, from: Rect, to: Rect) {
        view.translationX = (from.left - to.left).toFloat()
        view.translationY = (from.top - to.top).toFloat()
        view.animate().translationX(0f).translationY(0f).setDuration(SLIDE_MS).setInterpolator(SLIDE)
    }

    private fun enter(view: View) {
        view.alpha = 0f
        view.scaleX = 0.8f
        view.scaleY = 0.8f
        view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ENTER_MS).setInterpolator(DecelerateInterpolator(2f))
    }

    private fun leave(view: View) {
        if (view.visibility != VISIBLE || !ValueAnimator.areAnimatorsEnabled()) {
            remove(view)
            return
        }
        view.animate().cancel()
        view.animate().alpha(0f).scaleX(0.8f).scaleY(0.8f).setDuration(LEAVE_MS).withEndAction { remove(view) }
    }

    /** Where an icon is inside [cell] of a page, both in this view's coordinates. */
    fun iconPlaceIn(cell: Rect, page: Int): Rect {
        // All icons on a page have the same size, and the same room for a name.
        val labels = settings.homeLabels && page != DOCK
        val label = if (labels) AppIconView.labelHeight(resources.displayMetrics) else 0f
        val left = cell.centerX() - iconSizePx / 2
        val top = cell.top + ((cell.height() - iconSizePx - label) / 2).toInt()
        return Rect(left, top, left + iconSizePx, top + iconSizePx)
    }

    /** Set after adding a widget to the feed, to scroll to it. */
    var revealInFeed = false

    /** What landed makes one small jump, like a kangaroo. */
    private fun hop(view: View) {
        ObjectAnimator.ofFloat(view, TRANSLATION_Y, 0f, -dp(5f).toFloat(), 0f).setDuration(HOP_MS).start()
    }

    fun viewOf(id: Long): View? = shown[id]?.view

    fun gridOf(page: Int): CellGridView? = when (page) {
        DOCK -> dock
        FEED -> feed.grid
        else -> pager.pageAt(page) as CellGridView?
    }

    /** Where [area] of a page is in this view, once that page is showing. */
    fun boundsOf(page: Int, area: CellArea): Rect? {
        val bounds = gridOf(page)?.boundsOf(area) ?: return null
        val container = boundsOf(if (page == DOCK) dock else pager)
        bounds.offset(container.left, container.top - if (page == FEED) feed.scrollY else 0)
        return bounds
    }

    /** Bounds of a descendant, relative to this view. */
    fun boundsOf(view: View) = Rect(0, 0, view.width, view.height).also {
        it.offset(view.scrollX, view.scrollY) // Android counts from the view's content, which can be scrolled.
        offsetDescendantRectToMyCoords(view, it)
    }

    /** The cell position under a point in this view. */
    fun pointAt(x: Float, y: Float): DragPoint {
        val page = pageAt(y)
        val grid = grids.of(page)
        val area = boundsOf(if (page == DOCK) dock else pager)
        return DragPoint(
            page,
            (x - area.left) / area.width() * grid.columns,
            (y - area.top + if (page == FEED) feed.scrollY else 0) / area.height() * grid.rows,
        )
    }

    private fun remove(view: View) = (view.parent as? CellGridView)?.removeView(view)

    private fun createView(look: ItemLook): View {
        val id = look.placed.id
        val item = look.placed.item
        if (look.icon == null || item is WidgetItem) {
            return listener.createWidgetView(look.placed, item as WidgetItem).apply {
                setOnLongClickListener {
                    shown[id]?.let { listener.onItemLongClick(it.look.placed, this) }
                    true
                }
            }
        }
        val labelSize = AppIconView.LABEL_SP.takeIf { settings.homeLabels && look.placed.page != DOCK }
        return AppIconView(context, look.icon, look.label, labelSize).apply {
            if (item is FolderItem) contentDescription = resources.getString(R.string.spoken_folder, look.label)
            setOnClickListener { shown[id]?.let { listener.onItemClick(it.look.placed, this) } }
            setOnLongClickListener {
                shown[id]?.let { listener.onItemLongClick(it.look.placed, this) }
                true
            }
        }
    }

    /** While set, touches move between the pages, and nothing on the pages reacts. */
    var inOverview = false

    /** The size of a page that fits above [bottom], compared to normal. */
    fun overviewScale(bottom: Float) = min(OVERVIEW_SCALE, (bottom - paddingTop) / pager.height * OVERVIEW_FILL)

    /** From 0, the normal home screen, to 1: pages made smaller to fit above [bottom], without the dock. */
    fun setOverview(progress: Float, bottom: Float) {
        val room = bottom - paddingTop
        val small = overviewScale(bottom)
        val scale = 1 - (1 - small) * progress
        pager.pivotX = pager.width / 2f
        pager.pivotY = 0f
        pager.scaleX = scale
        pager.scaleY = scale
        pager.translationY = (room - pager.height * small) / 2 * progress
        pager.spread = progress
        dock.alpha = 1 - progress
        dock.visibility = if (progress == 1f) INVISIBLE else VISIBLE
        setBackgroundColor(Color.argb((OVERVIEW_DIM * progress).toInt(), 0, 0, 0))
    }

    private fun touchOverview(event: MotionEvent) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.x
            downY = event.y
            tapping = true
        }
        if (hypot(event.x - downX, event.y - downY) > touchSlop) tapping = false
        if (!pager.isDragging && swipes.onTouch(event)) return
        // The small page moves as far as the finger.
        val inPager = MotionEvent.obtain(event)
        inPager.transform(Matrix().apply { setScale(1 / pager.scaleX, 1 / pager.scaleY) })
        pager.track(inPager)
        inPager.recycle()
        if (event.actionMasked == MotionEvent.ACTION_UP && tapping &&
            event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()
        ) tapOverview(event.x - width / 2f)
    }

    private fun tapOverview(fromMiddle: Float) {
        val page = pager.currentPage
        when {
            abs(fromMiddle) < pager.width * pager.scaleX / 2 -> listener.onOverviewTap()
            fromMiddle < 0 -> pager.goToPage(page - 1)
            page < pager.pageCount - 1 -> pager.goToPage(page + 1)
            else -> listener.onAddPage()
        }
    }

    private val pinch = Pinch(context, { listener.onPinch(it) }, { listener.onPinchEnd() })
    private var pinching = false
    private var tapping = false

    /** The overview can close halfway a touch. What was touched first gets the rest. */
    private var touchingOverview = false

    private val emptyLongPress = Runnable { listener.onEmptyLongClick() }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            touchingOverview = inOverview
            pinching = false
        }
        // The fingers of a pinch never land at the same time, so the first may have started to swipe.
        val justStarted = event.eventTime - event.downTime < PINCH_START_MS
        val isPinch = pinch.onTouch(event, mayStart = justStarted || !pager.isDragging && !swipes.isSwiping)
        if (isPinch && !pinching) {
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            touch(cancel)
            cancel.recycle()
        }
        pinching = isPinch
        return isPinch || touch(event)
    }

    private fun touch(event: MotionEvent): Boolean {
        if (touchingOverview) {
            touchOverview(event)
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                if (itemAt(downX, downY) == null) {
                    postDelayed(emptyLongPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
            }
            MotionEvent.ACTION_MOVE ->
                if (hypot(event.x - downX, event.y - downY) > touchSlop) removeCallbacks(emptyLongPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(emptyLongPress)
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onInterceptTouchEvent(event: MotionEvent) = swipes.onTouch(event)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        swipes.onTouch(event)
        return true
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
        /** Swipes that start just above the dock still count as on the dock. */
        const val DOCK_SWIPE_MARGIN_DP = 20f
        const val HOP_MS = 220L
        const val SLIDE_MS = 300L
        const val ENTER_MS = 220L

        /** Starts slowly enough to see which way an icon goes. */
        val SLIDE = PathInterpolator(0.3f, 0f, 0.1f, 1f)
        const val LEAVE_MS = 140L
        const val LONGEST_WAIT_MS = 1000L

        // As in Nova Launcher.
        const val OVERVIEW_SCALE = 0.7f

        /** The part of the height that small pages can take. */
        const val OVERVIEW_FILL = 0.96f
        /** As dark as behind search and folders. */
        const val OVERVIEW_DIM = 77
        const val PINCH_START_MS = 300
    }
}
