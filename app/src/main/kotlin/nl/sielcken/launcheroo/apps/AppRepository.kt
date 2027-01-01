package nl.sielcken.launcheroo.apps

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Every launchable app, sorted by name and kept current while apps come and go. */
class AppRepository(private val context: Context, scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val reloads = Channel<Unit>(Channel.CONFLATED)
    private val state = MutableStateFlow<List<App>?>(null)

    /** Null until the first load has finished. */
    val apps: StateFlow<List<App>?> = state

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

    private fun load(): List<App> =
        launcherApps.profiles
            .flatMap { user ->
                val serial = users.getSerialNumberForUser(user)
                launcherApps.getActivityList(null, user).map { info ->
                    App(
                        info = info,
                        id = "${info.componentName.flattenToString()}#$serial",
                        label = info.label.toString(),
                        updatedAt = updateTime(info),
                    )
                }
            }
            .filter { it.packageName != context.packageName }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

    private fun updateTime(info: LauncherActivityInfo): Long = try {
        context.packageManager.getPackageInfo(info.componentName.packageName, 0).lastUpdateTime
    } catch (_: PackageManager.NameNotFoundException) {
        // Apps that exist only in a work profile are not visible here.
        info.firstInstallTime
    }
}
