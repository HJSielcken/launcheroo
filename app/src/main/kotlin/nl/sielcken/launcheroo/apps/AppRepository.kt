package nl.sielcken.launcheroo.apps

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Every launchable app, sorted by name and kept current while apps come and go. */
class AppRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val reloads = Channel<Unit>(Channel.CONFLATED)
    private val state = MutableStateFlow<List<LauncherActivityInfo>?>(null)

    /** Null until the first load has finished. */
    val apps: StateFlow<List<LauncherActivityInfo>?> = state

    init {
        launcherApps.registerCallback(
            object : LauncherApps.Callback() {
                override fun onPackageAdded(packageName: String, user: UserHandle) = reload()
                override fun onPackageChanged(packageName: String, user: UserHandle) = reload()
                override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()
                override fun onPackagesAvailable(names: Array<String>, user: UserHandle, replacing: Boolean) = reload()
                override fun onPackagesUnavailable(names: Array<String>, user: UserHandle, replacing: Boolean) = reload()
            },
            Handler(Looper.getMainLooper()),
        )
        scope.launch { for (request in reloads) state.value = load() }
        reload()
    }

    private fun reload() {
        reloads.trySend(Unit)
    }

    private fun load(): List<LauncherActivityInfo> =
        launcherApps.profiles
            .flatMap { launcherApps.getActivityList(null, it) }
            .filter { it.componentName.packageName != context.packageName }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label.toString() })
}
