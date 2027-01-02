package nl.sielcken.launcheroo.home

import android.animation.ObjectAnimator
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
        shown.entries.removeIf { (id, item) -> (id !in ids).also { if (it) remove(item.view) } }
        for (look in looks) {
            val page = gridOf(look.placed.page) ?: continue
            val current = shown[look.placed.id]
            val sameLook = current != null && current.look.icon === look.icon && current.look.label == look.label &&
                current.look.placed.item == look.placed.item && (current.look.placed.page == DOCK) == (look.placed.page == DOCK)
            val view = if (sameLook) current.view else createView(look).also { current?.let { old -> remove(old.view) } }
            shown[look.placed.id] = Shown(look, view)
            view.visibility = VISIBLE
            page.place(view, look.placed.area)
            if (revealInFeed && current == null && look.placed.page == FEED) {
                revealInFeed = false
                feed.reveal(view)
            }
            val moved = current == null || !sameLook || current.look.placed != look.placed
            if (hopAfterDrop && moved && view is AppIconView) hop(view)
        }
        hopAfterDrop = false
    }

    /** Set after adding a widget to the feed, to scroll to it. */
    var revealInFeed = false

    /** Set after a drop: what landed makes two small jumps, like a kangaroo. */
    var hopAfterDrop = false

    private fun hop(view: View) {
        val high = -dp(10f).toFloat()
        ObjectAnimator.ofFloat(view, TRANSLATION_Y, 0f, high, 0f, high / 3, 0f).setDuration(HOP_MS).start()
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
        val labelSize = LABEL_SP.takeIf { settings.homeLabels && look.placed.page != DOCK }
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
        const val HOP_MS = 360L
        const val LABEL_SP = 13f

        // As in Nova Launcher.
        const val OVERVIEW_SCALE = 0.7f

        /** The part of the height that small pages can take. */
        const val OVERVIEW_FILL = 0.96f
        const val OVERVIEW_DIM = 110
        const val PINCH_START_MS = 300
    }
}
