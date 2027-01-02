package nl.sielcken.launcheroo.home

import android.animation.ValueAnimator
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
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import nl.sielcken.launcheroo.ui.PRESSED_SCALE
import nl.sielcken.launcheroo.ui.PRESS_MS
import nl.sielcken.launcheroo.ui.RELEASE_MS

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
        labelPaint(it, resources.displayMetrics).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            setShadowLayer(dp(2f), 0f, dp(1f), 0xB0000000.toInt())
        }
    }
    private val fullTextSize = labelPaint?.textSize ?: 0f
    private var shownLabel = label
    private val labelGap = dp(LABEL_GAP_DP)

    init {
        contentDescription = label
        isClickable = true
        isLongClickable = true
        isFocusable = true
    }

    /** Where the icon itself is drawn, used as the origin of the launch animation. */
    val iconBounds: Rect
        get() {
            val left = (width - icon.width) / 2
            val top = ((height - icon.height - labelHeight) / 2).toInt()
            return Rect(left, top, left + icon.width, top + icon.height)
        }

    /** Shows only the name, while the icon is still on its way. */
    var hidesIcon = false
        set(value) {
            field = value
            invalidate()
        }

    /** With the space above it. */
    val labelHeight get() = labelPaint?.let { labelGap + it.fontMetrics.run { descent - ascent } } ?: 0f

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
        if (!hidesIcon) {
            canvas.save()
            canvas.scale(iconScale, iconScale, bounds.exactCenterX(), bounds.exactCenterY())
            canvas.drawBitmap(icon, bounds.left.toFloat(), bounds.top.toFloat(), iconPaint)
            canvas.restore()
        }
        val paint = labelPaint ?: return
        val baseline = bounds.bottom + labelGap - paint.fontMetrics.ascent
        canvas.drawText(shownLabel, 0, shownLabel.length, width / 2f, baseline, paint)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (isPressed == wasPressed) return
        wasPressed = isPressed
        press?.cancel()
        press = ValueAnimator.ofFloat(iconScale, if (isPressed) PRESSED_SCALE else 1f).apply {
            duration = if (isPressed) PRESS_MS else RELEASE_MS
            interpolator = if (isPressed) DecelerateInterpolator() else OvershootInterpolator()
            addUpdateListener {
                iconScale = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private var wasPressed = false
    private var press: ValueAnimator? = null
    private var iconScale = 1f

    private fun dp(value: Float) = value * resources.displayMetrics.density

    companion object {
        private const val SMALLEST_LABEL_DP = 10f
        private const val LABEL_GAP_DP = 2f
        const val LABEL_SP = 13f

        private fun labelPaint(sizeSp: Float, metrics: DisplayMetrics) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, metrics)
            typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        }

        /** The room that a name takes below an icon. */
        fun labelHeight(metrics: DisplayMetrics) =
            LABEL_GAP_DP * metrics.density + labelPaint(LABEL_SP, metrics).fontMetrics.run { descent - ascent }
    }
}
