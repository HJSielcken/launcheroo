package nl.sielcken.launcheroo.nova

import java.net.URLDecoder

/** The parts of a Nova Launcher backup that Launcheroo can use. */
class NovaBackup(
    val settings: Map<String, String>,
    val items: List<NovaItem>,
    val drawerFolders: List<NovaDrawerFolder>,
    val hiddenApps: List<NovaApp> = emptyList(),
    val editedApps: List<NovaEdit> = emptyList(),
)

/** [component] is "package/class". Nova uses profile -1 for the main user. */
data class NovaApp(val component: String, val profile: Long)

/** An app with its own name or icon. */
class NovaEdit(val app: NovaApp, val name: String?, val icon: ByteArray?)

/** A row of Nova's "favorites" table. */
data class NovaItem(
    val id: Long,
    val title: String,
    val intent: String?,
    /** [DESKTOP], [DOCK_CONTAINER], the id of a folder, or a drawer folder. */
    val container: Long,
    val screen: Int,
    val cellX: Float,
    val cellY: Float,
    val spanX: Float,
    val spanY: Float,
    val type: Int,
    val widget: String?,
    val swipeUpIntent: String?,
    val profile: Long,
    val rank: Int,
) {
    companion object {
        const val DESKTOP = -100L
        const val DOCK_CONTAINER = -101L
        const val APP = 0
        const val FOLDER = 2
        const val WIDGET = 4

        /** Apps in a drawer folder have this minus the folder's id as their container. */
        const val DRAWER_FOLDERS = -200L
    }
}

data class NovaDrawerFolder(val id: Long, val title: String)

/** The full "package/class" that an intent text opens, or null when it does not name one. */
fun componentOf(intent: String?): String? {
    val value = intent?.split(';')?.find { it.startsWith("component=") }?.removePrefix("component=") ?: return null
    return fullComponent(URLDecoder.decode(value, "UTF-8"))
}

fun fullComponent(text: String): String? {
    val (packageName, className) = text.split('/').takeIf { it.size == 2 } ?: return null
    return "$packageName/" + if (className.startsWith('.')) packageName + className else className
}
