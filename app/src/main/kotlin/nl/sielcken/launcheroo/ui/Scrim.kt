package nl.sielcken.launcheroo.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View

/** Makes home and the wallpaper darker behind what is open. */
@SuppressLint("ViewConstructor")
class Scrim(
    context: Context,
    /** Whether touches next to what is opening should not reach home. */
    private val blocksTouch: () -> Boolean,
) : View(context) {
    private val wanted = HashMap<String, Float>()

    init {
        setBackgroundColor(Color.BLACK)
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** [amount] is from 0 to 1. The darkest wish of everything that is open counts. */
    fun dim(by: String, amount: Float) {
        wanted[by] = amount
        alpha = wanted.values.max()
        visibility = if (alpha > 0f) VISIBLE else INVISIBLE
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = blocksTouch()
}
