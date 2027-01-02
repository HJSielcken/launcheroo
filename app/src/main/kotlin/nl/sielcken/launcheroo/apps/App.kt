package nl.sielcken.launcheroo.apps

import android.content.pm.LauncherActivityInfo

/** A launchable app. [id] stays the same across restarts and app updates. */
class App(
    val info: LauncherActivityInfo,
    val id: String,
    val originalLabel: String,
    val updatedAt: Long,
    val edit: AppEdit = AppEdit(),
) : Searchable {
    val packageName: String get() = info.componentName.packageName
    override val label = edit.name ?: originalLabel
    override val searchText: String = normalizeForSearch(label)
    override val otherSearchText = edit.name?.let { normalizeForSearch(originalLabel) }

    /** Changes when the icon may look different. */
    val iconVersion = updatedAt to edit.icon

    fun with(edit: AppEdit) = App(info, id, originalLabel, updatedAt, edit)
}
