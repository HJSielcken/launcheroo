package nl.sielcken.launcheroo.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.View

/** One app icon with an optional label, drawn directly to keep the view tree flat. */
@SuppressLint("ViewConstructor")
class AppIconView(
    context: Context,
    val icon: Bitmap,
    private val label: CharSequence,
    labelSizeSp: Float?,
) : View(context) {

    private val iconPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val labelPaint = labelSizeSp?.let {
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, it, resources.displayMetrics)
            typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            setShadowLayer(dp(2f), 0f, dp(1f), 0xB0000000.toInt())
        }
    }
    private val fullTextSize = labelPaint?.textSize ?: 0f
    private var shownLabel = label
    private val labelGap = dp(2f)

    init {
        contentDescription = label
        isClickable = true
        isLongClickable = true
        isFocusable = true
    }

    /** Where the icon itself is drawn, used as the origin of the launch animation. */
    val iconBounds: Rect
        get() {
            val labelHeight = labelPaint?.let { labelGap + it.fontMetrics.run { descent - ascent } } ?: 0f
            val left = (width - icon.width) / 2
            val top = ((height - icon.height - labelHeight) / 2).toInt()
            return Rect(left, top, left + icon.width, top + icon.height)
        }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val paint = labelPaint ?: return
        // With large text, the name shrinks until it fits below the icon.
        paint.textSize = fullTextSize
        val room = h - icon.height - labelGap
        val needed = paint.fontMetrics.run { descent - ascent }
        if (needed > room) paint.textSize = (fullTextSize * room / needed).coerceAtLeast(dp(SMALLEST_LABEL_DP))
        shownLabel = TextUtils.ellipsize(label, paint, w - dp(4f), TextUtils.TruncateAt.END)
    }

    override fun onDraw(canvas: Canvas) {
        val bounds = iconBounds
        iconPaint.alpha = if (isPressed) 160 else 255
        canvas.drawBitmap(icon, bounds.left.toFloat(), bounds.top.toFloat(), iconPaint)
        val paint = labelPaint ?: return
        val baseline = bounds.bottom + labelGap - paint.fontMetrics.ascent
        canvas.drawText(shownLabel, 0, shownLabel.length, width / 2f, baseline, paint)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private companion object {
        const val SMALLEST_LABEL_DP = 10f
    }
}
