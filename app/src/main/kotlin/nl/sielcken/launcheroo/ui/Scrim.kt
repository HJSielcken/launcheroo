package nl.sielcken.launcheroo.ui

import android.content.Context
import android.graphics.Color
import android.view.View

/** Makes home and the wallpaper darker behind what is open. */
class Scrim(context: Context) : View(context) {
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
}
