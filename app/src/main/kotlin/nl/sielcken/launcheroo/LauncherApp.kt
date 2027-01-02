package nl.sielcken.launcheroo

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.apps.AppRepository
import nl.sielcken.launcheroo.apps.edited
import nl.sielcken.launcheroo.apps.iconFolder
import nl.sielcken.launcheroo.data.LaunchHistory
import nl.sielcken.launcheroo.data.jsonStore
import nl.sielcken.launcheroo.home.FEED
import nl.sielcken.launcheroo.home.HomeLayout
import nl.sielcken.launcheroo.settings.Settings
import java.io.File

@Serializable
data class BeforeImport(val settings: Settings? = null, val layout: HomeLayout? = null)

/** Holds what must outlive the activity, so returning home never reloads the app list. */
class LauncherApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val apps: AppRepository by lazy { AppRepository(this, scope) }

    private val historyStore by lazy {
        jsonStore(this, scope, "launch-history.json", LaunchHistory.serializer(), LaunchHistory())
    }
    val history: StateFlow<LaunchHistory> by lazy {
        historyStore.data.stateIn(scope, SharingStarted.Eagerly, LaunchHistory())
    }

    private val layoutStore by lazy {
        jsonStore(this, scope, "home-layout.json", HomeLayout.serializer(), HomeLayout())
    }

    private val settingsStore by lazy {
        jsonStore(this, scope, "settings.json", Settings.serializer(), Settings())
    }

    /** Null until they have been read from disk. */
    val savedSettings: StateFlow<Settings?> by lazy { settingsStore.data.stateIn(scope, SharingStarted.Eagerly, null) }
    val settings: StateFlow<Settings> by lazy { settingsStore.data.stateIn(scope, SharingStarted.Eagerly, Settings()) }

    fun updateSettings(change: (Settings) -> Settings) {
        scope.launch { settingsStore.updateData { change(it) } }
    }

    /** Null until it has been read from disk. */
    val layout: StateFlow<HomeLayout?> by lazy { layoutStore.data.stateIn(scope, SharingStarted.Eagerly, null) }

    fun updateLayout(change: (HomeLayout) -> HomeLayout) {
        scope.launch { layoutStore.updateData { change(it) } }
    }

    /** Installed apps with the user's own names and icons. Null until both are read. */
    val shownApps: StateFlow<List<App>?> by lazy {
        val edits = savedSettings.filterNotNull().map { it.apps }.distinctUntilChanged()
        combine(apps.apps, edits) { installed, edit -> installed?.edited(edit) }.stateIn(scope, SharingStarted.Eagerly, null)
    }

    private val undoStore by lazy {
        jsonStore(this, scope, "before-import.json", BeforeImport.serializer(), BeforeImport())
    }

    /** How everything was before the last import. */
    val beforeImport: StateFlow<BeforeImport> by lazy { undoStore.data.stateIn(scope, SharingStarted.Eagerly, BeforeImport()) }

    /** Keeps the feed, because Nova has none. [iconFiles] are images by file name. */
    fun applyImport(settings: Settings, layout: HomeLayout, iconFiles: Map<String, ByteArray>) {
        scope.launch(Dispatchers.IO) {
            val folder = iconFolder(this@LauncherApp).apply { mkdirs() }
            iconFiles.forEach { (name, image) -> File(folder, name).writeBytes(image) }
            undoStore.updateData { BeforeImport(settingsStore.data.first(), layoutStore.data.first()) }
            settingsStore.updateData { settings }
            layoutStore.updateData { now -> now.feed.fold(layout) { new, widget -> new.add(widget.item, FEED, widget.area) } }
        }
    }

    fun undoImport() {
        scope.launch {
            val before = undoStore.data.first()
            settingsStore.updateData { before.settings ?: it }
            layoutStore.updateData { before.layout ?: it }
            undoStore.updateData { BeforeImport() }
        }
    }

    fun recordPick(query: String, app: App) {
        scope.launch { historyStore.updateData { it.afterPick(query, app.id) } }
    }

    fun recordLaunch(app: App) {
        scope.launch { historyStore.updateData { it.afterLaunch(app.id, System.currentTimeMillis()) } }
    }
}
