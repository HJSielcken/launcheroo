package nl.sielcken.launcheroo.apps

import android.content.pm.LauncherActivityInfo

/** A launchable app. [id] stays the same across restarts and app updates. */
class App(
    val info: LauncherActivityInfo,
    val id: String,
    override val label: String,
    val updatedAt: Long,
) : Searchable {
    val packageName: String get() = info.componentName.packageName
    override val searchText: String = normalizeForSearch(label)
}
