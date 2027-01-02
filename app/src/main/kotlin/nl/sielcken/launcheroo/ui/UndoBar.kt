package nl.sielcken.launcheroo.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import nl.sielcken.launcheroo.R

/** A button that shows for a few seconds after something was removed. */
@SuppressLint("ViewConstructor")
class UndoBar(context: Context) : TextView(context) {
    private var onExpired: () -> Unit = {}
    private val expire = Runnable { hide() }

    init {
        val density = resources.displayMetrics.density
        setText(R.string.undo)
        textSize = 16f
        gravity = Gravity.CENTER
        setTextColor(0xFFFFFFFF.toInt())
        minHeight = (48 * density).toInt()
        setPadding((28 * density).toInt(), 0, (28 * density).toInt(), 0)
        background = GradientDrawable().apply {
            cornerRadius = 24 * density
            setColor(PanelColor.toArgb())
        }
        visibility = GONE
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }

    /** [message] is only spoken. */
    fun show(message: String, onUndo: () -> Unit, onExpired: () -> Unit) {
        hide()
        this.onExpired = onExpired
        setOnClickListener {
            onUndo()
            hide()
        }
        visibility = VISIBLE
        contentDescription = message
        bringToFront()
        val accessibility = context.getSystemService(AccessibilityManager::class.java)
        val time = if (accessibility.isTouchExplorationEnabled) SPOKEN_MS else SHOW_MS
        postDelayed(expire, accessibility.getRecommendedTimeoutMillis(time, FLAG_CONTENT_CONTROLS).toLong())
    }

    private fun hide() {
        if (visibility == GONE) return
        removeCallbacks(expire)
        visibility = GONE
        contentDescription = null
        onExpired()
    }

    private companion object {
        const val SHOW_MS = 8000
        const val SPOKEN_MS = 30_000
    }
}
