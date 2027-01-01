package nl.sielcken.launcheroo.settings

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import kotlinx.coroutines.flow.StateFlow
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.ui.LauncherooTheme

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
) : FrameLayout(context) {

    var isOpen by mutableStateOf(false)
        private set

    private val panel = ComposeView(context).apply {
        setContent { if (isOpen) LauncherooTheme { SettingsPanel(settings, apps, pages, novaImport, onChange, ::close) } }
    }

    init {
        visibility = GONE
        isClickable = true // The preview is only for looking.
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))
    }

    fun open() {
        if (isOpen) return
        isOpen = true
        visibility = VISIBLE
        panel.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, (home.height * (1 - PREVIEW)).toInt(), Gravity.BOTTOM)
        panel.translationY = home.height * (1 - PREVIEW)
        panel.animate().translationY(0f).setDuration(ANIMATION_MS)
        home.pivotX = home.width / 2f
        home.pivotY = 0f
        home.animate().scaleX(PREVIEW).scaleY(PREVIEW).setDuration(ANIMATION_MS)
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        visibility = GONE
        home.animate().scaleX(1f).scaleY(1f).setDuration(ANIMATION_MS)
        onClosed()
    }

    private companion object {
        const val PREVIEW = 0.48f
        const val ANIMATION_MS = 250L
    }
}
