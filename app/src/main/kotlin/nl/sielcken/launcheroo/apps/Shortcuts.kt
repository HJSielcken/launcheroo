package nl.sielcken.launcheroo.apps

import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo

private const val MAX_SHORTCUTS = 4

/** What an app offers in its long-press menu. Android only tells the default launcher. */
fun shortcutsOf(app: App, launcherApps: LauncherApps): List<ShortcutInfo> {
    if (!launcherApps.hasShortcutHostPermission()) return emptyList()
    val query = LauncherApps.ShortcutQuery()
        .setActivity(app.info.componentName)
        .setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC,
        )
    return try {
        launcherApps.getShortcuts(query, app.info.user).orEmpty()
            .filter { it.isEnabled }
            .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
            .take(MAX_SHORTCUTS)
    } catch (_: IllegalStateException) {
        emptyList() // The profile is locked.
    }
}
