package nl.sielcken.launcheroo.apps

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Size and icon pack of every icon. */
data class IconStyle(val sizePx: Int, val pack: String?)

/** Keeps every rendered icon in memory, so lists never draw icons while scrolling. */
class IconStore(private val context: Context, initialStyle: IconStyle) {
    private class Entry(val updatedAt: Long, val style: IconStyle, val bitmap: Bitmap)
    private class Look(val style: IconStyle, val renderer: IconRenderer)

    private val icons = ConcurrentHashMap<String, Entry>()

    @Volatile
    private var look: Look? = null

    /** Changing this makes lists draw their icons again. */
    var style by mutableStateOf(initialStyle)

    /** The icon if it is ready, without waiting. */
    fun cached(app: App): Bitmap? =
        icons[app.id]?.takeIf { it.updatedAt == app.updatedAt && it.style == style }?.bitmap

    suspend fun get(app: App): Bitmap = cached(app) ?: withContext(Dispatchers.Default) {
        val renderer = rendererFor(style)
        cached(app) ?: renderer.renderer.render(app).also { icons[app.id] = Entry(app.updatedAt, renderer.style, it) }
    }

    suspend fun prepare(apps: List<App>) {
        icons.keys.retainAll(apps.mapTo(HashSet()) { it.id })
        apps.forEach { get(it) }
    }

    /** Reads the icon pack once, also when many icons are asked for at the same time. */
    @Synchronized
    private fun rendererFor(style: IconStyle): Look = look?.takeIf { it.style == style } ?: run {
        val packages = context.packageManager
        val pack = style.pack?.let { IconPack.load(packages, it) }
        Look(style, IconRenderer(packages, style.sizePx, context.resources.displayMetrics.densityDpi, pack))
            .also { look = it }
    }
}
