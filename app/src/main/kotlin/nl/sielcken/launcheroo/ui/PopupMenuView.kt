package nl.sielcken.launcheroo.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import kotlin.math.roundToInt

class MenuItem(val title: String, val icon: Drawable?, val startsGroup: Boolean, val action: () -> Unit)

/** The menu of a long press. It is not a window, so it can open while the finger is still down. */
@SuppressLint("ViewConstructor")
class PopupMenuView(context: Context) : FrameLayout(context), Panel {
    private val density = resources.displayMetrics.density
    private val rows = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(8), 0, dp(8))
    }
    private val card = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        setBackgroundColor(RaisedColor.toArgb())
        clipToOutline = true
        elevation = 8 * density
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, 24 * density)
        }
        addView(rows, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    override var isOpen = false
        private set

    init {
        visibility = INVISIBLE
        setOnClickListener { close() }
        addView(card)
    }

    /** Opens below [anchor], or above it when there is no room. */
    fun open(anchor: Rect, items: List<MenuItem>) {
        rows.removeAllViews()
        items.forEachIndexed { index, item ->
            if (item.startsGroup && index > 0) rows.addView(line(), lineSize())
            rows.addView(row(item))
        }
        card.scrollTo(0, 0)

        val insets = rootWindowInsets?.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
        )
        val margin = dp(8)
        val screen = parent as View
        val top = (insets?.top ?: 0) + margin
        val bottom = screen.height - (insets?.bottom ?: 0) - margin
        card.minimumWidth = dp(180)
        card.measure(
            MeasureSpec.makeMeasureSpec(minOf(dp(280), screen.width - 2 * margin), MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.AT_MOST),
        )
        val width = card.measuredWidth
        val height = card.measuredHeight
        val below = anchor.bottom + margin + height <= bottom
        val x = (anchor.centerX() - width / 2).coerceIn(margin, maxOf(margin, screen.width - margin - width))
        val y = (if (below) anchor.bottom + margin else anchor.top - margin - height).coerceIn(top, maxOf(top, bottom - height))
        card.layoutParams = LayoutParams(width, height).apply {
            leftMargin = x
            topMargin = y
        }

        isOpen = true
        visibility = VISIBLE
        bringToFront()
        panelChanged()
        card.animate().cancel()
        // It grows out of what was pressed.
        card.pivotX = (anchor.centerX() - x).toFloat().coerceIn(0f, width.toFloat())
        card.pivotY = if (below) 0f else height.toFloat()
        card.scaleX = 0.8f
        card.scaleY = 0.8f
        card.alpha = 0f
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(OPEN_MS).setInterpolator(DecelerateInterpolator(2f))
            .withEndAction(null)
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        panelChanged()
        card.animate().cancel()
        card.animate().scaleX(0.92f).scaleY(0.92f).alpha(0f).setDuration(CLOSE_MS).withEndAction { visibility = INVISIBLE }
    }

    private fun row(item: MenuItem) = TextView(context).apply {
        text = item.title
        textSize = 16f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(48)
        setPadding(dp(20), dp(8), dp(24), dp(8))
        item.icon?.let {
            it.setBounds(0, 0, dp(24), dp(24))
            setCompoundDrawablesRelative(it, null, null, null)
            compoundDrawablePadding = dp(16)
        }
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, Color.WHITE.toDrawable())
        setOnClickListener {
            if (!isOpen) return@setOnClickListener // It is already closing.
            close()
            item.action()
        }
    }

    /** As wide as the rows, without making the menu wider. */
    private fun line() = object : View(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val exact = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
            setMeasuredDimension(if (exact) MeasureSpec.getSize(widthMeasureSpec) else 0, dp(1))
        }
    }.apply { setBackgroundColor(FieldColor.toArgb()) }

    private fun lineSize() = LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { setMargins(0, dp(8), 0, dp(8)) }

    private fun dp(value: Int) = (value * density).roundToInt()

    private companion object {
        const val OPEN_MS = 180L
        const val CLOSE_MS = 120L
    }
}
