package nl.sielcken.launcheroo.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.doOnNextLayout
import nl.sielcken.launcheroo.R
import kotlin.math.abs

/** Widgets below each other on the cells of a home page, as far down as needed, and a button to add one. */
@SuppressLint("ViewConstructor")
class FeedView(context: Context, grid: GridSize, onAdd: () -> Unit) : ScrollView(context) {

    /** Rows are as high as on a home page, and there are as many as the widgets need. */
    private class Rows(context: Context, grid: GridSize) : CellGridView(context, grid) {
        var pageHeight = 0
            set(value) {
                if (field == value) return
                field = value
                requestLayout()
            }

        override fun rowsHeightFor(height: Int) = pageHeight
        override fun heightFor(available: Int) = gridLine(bottomRow, grid.unitsY, pageHeight)
    }

    private val rows = Rows(context, grid)
    val grid: CellGridView get() = rows
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(rows, MATCH_PARENT, WRAP_CONTENT)
        val add = TextView(context).apply {
            id = R.id.feed_add
            text = "+"
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setShadowLayer(4 * resources.displayMetrics.density, 0f, 0f, Color.BLACK)
            contentDescription = context.getString(R.string.add_widget)
            setOnClickListener { onAdd() }
        }
        addView(add, MATCH_PARENT, (ADD_DP * resources.displayMetrics.density).toInt())
    }
    private var downX = 0f
    private var downY = 0f

    init {
        isVerticalScrollBarEnabled = false
        addView(content, MATCH_PARENT, WRAP_CONTENT)
    }

    fun reveal(view: View) = view.doOnNextLayout { post { smoothScrollTo(0, view.top) } }

    /** Moves [view] to the top, with a page of room below it to make it higher. */
    fun startResize(view: View) {
        content.setPadding(0, 0, 0, height)
        doOnNextLayout { scrollTo(0, view.top) }
    }

    fun endResize() = content.setPadding(0, 0, 0, 0)

    /** Sideways swipes belong to the pages. */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
            }
            MotionEvent.ACTION_MOVE -> if (abs(event.x - downX) > abs(event.y - downY)) return false
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        rows.pageHeight = MeasureSpec.getSize(heightMeasureSpec)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private companion object {
        const val ADD_DP = 64f
    }
}
