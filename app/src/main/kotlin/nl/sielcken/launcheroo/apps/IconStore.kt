package nl.sielcken.launcheroo.apps

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Keeps every rendered icon in memory, so lists never draw icons while scrolling. */
class IconStore(private val renderer: IconRenderer) {
    private class Entry(val updatedAt: Long, val bitmap: Bitmap)

    private val icons = ConcurrentHashMap<String, Entry>()

    /** The icon if it is ready, without waiting. */
    fun cached(app: App): Bitmap? = icons[app.id]?.takeIf { it.updatedAt == app.updatedAt }?.bitmap

    suspend fun get(app: App): Bitmap = cached(app) ?: withContext(Dispatchers.Default) {
        cached(app) ?: renderer.render(app.info).also { icons[app.id] = Entry(app.updatedAt, it) }
    }

    suspend fun prepare(apps: List<App>) {
        icons.keys.retainAll(apps.mapTo(HashSet()) { it.id })
        apps.forEach { get(it) }
    }
}
