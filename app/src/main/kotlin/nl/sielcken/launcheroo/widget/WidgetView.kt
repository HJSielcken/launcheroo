package nl.sielcken.launcheroo.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.ScrollView
import kotlin.math.hypot

class WidgetHost(context: Context) : AppWidgetHost(context, HOST_ID) {
    override fun onCreateView(context: Context, widgetId: Int, info: AppWidgetProviderInfo?): AppWidgetHostView =
        WidgetView(context)

    private companion object {
        const val HOST_ID = 1
    }
}

/** A widget that fills its cells completely and can be picked up with a long press. */
class WidgetView(context: Context) : AppWidgetHostView(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPress = Runnable { performLongClick() }
    private var downX = 0f
    private var downY = 0f
    private var touchedList: View? = null

    /** Android adds a margin around widgets by default. */
    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        super.setAppWidget(appWidgetId, info)
        setPadding(0, 0, 0, 0)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val density = resources.displayMetrics.density
        if (w > 0 && h > 0) post { updateAppWidgetSize(Bundle(), listOf(SizeF(w / density, h / density))) }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                // In the feed, a list first scrolls itself and then the feed. A short list leaves it all to the feed.
                touchedList = listAt(this, downX.toInt(), downY.toInt())
                touchedList?.let { it.isNestedScrollingEnabled = it.canScroll }
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE ->
                if (hypot(event.x - downX, event.y - downY) > touchSlop) removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
        }
        super.dispatchTouchEvent(event)
        return true // Keeps receiving the gesture, also where the widget itself has nothing to tap.
    }

    /** Lists claim every swipe, also when they have nothing to scroll. Then it is a swipe on home. */
    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (!disallowIntercept || touchedList?.canScroll != false) super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(longPress)
    }

    /** Whether there is a list at this point of the widget that has more than it shows. */
    fun hasListAt(x: Int, y: Int): Boolean = listAt(this, x, y)?.canScroll == true

    private val View.canScroll get() = canScrollVertically(1) || canScrollVertically(-1)

    private fun listAt(view: View, x: Int, y: Int): View? {
        if (view.visibility != VISIBLE || !Rect(0, 0, view.width, view.height).contains(x, y)) return null
        if (view is AbsListView || view is ScrollView) return view
        if (view !is ViewGroup) return null
        return (0 until view.childCount).firstNotNullOfOrNull {
            val child = view.getChildAt(it)
            listAt(child, x - child.left + view.scrollX, y - child.top + view.scrollY)
        }
    }
}
