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
            setColor(FieldColor.toArgb())
        }
        visibility = GONE
    }

    /** [message] is only spoken. */
    fun show(message: String, onUndo: () -> Unit, onExpired: () -> Unit) {
        expireNow()
        this.onExpired = onExpired
        isWaiting = true
        setOnClickListener {
            if (isWaiting) onUndo()
            hide()
        }
        contentDescription = message
        accessibilityPaneTitle = null
        animate().cancel()
        visibility = VISIBLE
        alpha = 0f
        translationY = RISE_DP * resources.displayMetrics.density
        animate().alpha(1f).translationY(0f).setDuration(SHOW_ANIMATION_MS).withEndAction(null)
        // Spoken once the menu that was open has finished closing.
        postDelayed({ if (visibility == VISIBLE && contentDescription == message) accessibilityPaneTitle = message }, SPEAK_AFTER_MS)
        bringToFront()
        val accessibility = context.getSystemService(AccessibilityManager::class.java)
        val time = if (accessibility.isTouchExplorationEnabled) SPOKEN_MS else SHOW_MS
        postDelayed(expire, accessibility.getRecommendedTimeoutMillis(time, FLAG_CONTENT_CONTROLS).toLong())
    }

    private fun hide() {
        if (!expireNow()) return
        animate().alpha(0f).translationY(RISE_DP * resources.displayMetrics.density).setDuration(HIDE_ANIMATION_MS)
            .withEndAction { visibility = GONE }
    }

    /** Returns false when there was nothing to undo. */
    private fun expireNow(): Boolean {
        if (!isWaiting) return false
        isWaiting = false
        removeCallbacks(expire)
        onExpired()
        return true
    }

    private var isWaiting = false

    private companion object {
        const val RISE_DP = 16f
        const val SHOW_ANIMATION_MS = 180L
        const val HIDE_ANIMATION_MS = 120L
        const val SHOW_MS = 8000
        const val SPOKEN_MS = 30_000
        const val SPEAK_AFTER_MS = 1000L
    }
}
