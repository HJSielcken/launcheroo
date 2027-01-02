package nl.sielcken.launcheroo.settings

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import kotlinx.coroutines.flow.StateFlow
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.ui.LauncherooTheme
import nl.sielcken.launcheroo.ui.Panel
import nl.sielcken.launcheroo.ui.panelChanged

/** Settings on the lower half of the screen. The real home screen shrinks above it as a live preview. */
@SuppressLint("ViewConstructor")
class SettingsOverlay(
    context: Context,
    private val home: View,
    settings: StateFlow<Settings>,
    apps: StateFlow<List<App>?>,
    pages: SettingsPages,
    novaImport: SettingsImport,
    onChange: ((Settings) -> Settings) -> Unit,
    private val onClosed: () -> Unit,
) : FrameLayout(context), Panel {

    override var isOpen = false
        private set

    /** Also while it slides away. */
    private var hasContent by mutableStateOf(false)

    private var query by mutableStateOf("")
    private val panelHeight get() = (home.height * (1 - PREVIEW)).toInt()

    private val panel = ComposeView(context).apply {
        setContent {
            if (hasContent) LauncherooTheme {
                SettingsPanel(
                    settings, apps, pages, novaImport, query, { query = it }, ::expand, onChange, { close() },
                )
            }
        }
    }

    init {
        visibility = GONE
        accessibilityPaneTitle = context.getString(R.string.settings)
        isClickable = true // The preview is only for looking.
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))
    }

    fun open() {
        if (isOpen) return
        isOpen = true
        hasContent = true
        query = ""
        visibility = VISIBLE
        panelChanged()
        panel.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, panelHeight, Gravity.BOTTOM)
        panel.translationY = panelHeight.toFloat()
        panel.animate().cancel()
        panel.animate().translationY(0f).setDuration(ANIMATION_MS).setInterpolator(OPEN_CURVE).withEndAction(null)
        home.pivotX = home.width / 2f
        home.pivotY = 0f
        home.animate().scaleX(PREVIEW).scaleY(PREVIEW).setDuration(ANIMATION_MS).setInterpolator(OPEN_CURVE)
    }

    /** While searching, the panel covers the preview to make room for the keyboard. */
    private fun expand(searching: Boolean) {
        val height = if (searching) (home.height * SEARCH_HEIGHT).toInt() else panelHeight
        if (panel.layoutParams.height == height) return
        panel.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, height, Gravity.BOTTOM)
    }

    /** Leaves the search first, then the settings. */
    fun back() {
        if (query.isEmpty()) return close()
        query = ""
        panel.clearFocus()
    }

    fun close(animate: Boolean = true) {
        if (!isOpen) return
        isOpen = false
        panelChanged()
        windowInsetsController?.hide(WindowInsets.Type.ime())
        panel.animate().cancel()
        home.animate().cancel()
        if (animate) {
            panel.animate().translationY(panel.height.toFloat()).setDuration(CLOSE_MS).setInterpolator(CLOSE_CURVE)
                .withEndAction(::hide)
            home.animate().scaleX(1f).scaleY(1f).setDuration(ANIMATION_MS).setInterpolator(OPEN_CURVE)
        } else {
            hide()
            home.scaleX = 1f
            home.scaleY = 1f
        }
        onClosed()
    }

    private fun hide() {
        hasContent = false
        visibility = GONE
    }

    private companion object {
        const val PREVIEW = 0.48f
        const val SEARCH_HEIGHT = 0.94f
        const val ANIMATION_MS = 300L
        const val CLOSE_MS = 220L
        val OPEN_CURVE = PathInterpolator(0.2f, 0.6f, 0.1f, 1f)
        val CLOSE_CURVE = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
    }
}
