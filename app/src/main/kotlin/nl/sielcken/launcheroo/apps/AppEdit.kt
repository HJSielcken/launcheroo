package nl.sielcken.launcheroo.apps

import kotlinx.serialization.Serializable

/** What the user changed about an app. It holds everywhere the app is shown. */
@Serializable
data class AppEdit(
    val name: String? = null,
    /** [OWN_ICON], [ICON_FILE] with a file name, or "package/image" from an icon pack. Null follows the settings. */
    val icon: String? = null,
    /** Not in the drawer's list. Search still finds it. */
    val hidden: Boolean = false,
)

const val OWN_ICON = "own"
const val ICON_FILE = "file:"

/** The apps as the user wants to see them. */
fun List<App>.edited(edits: Map<String, AppEdit>): List<App> =
    if (edits.isEmpty()) this else map { app -> edits[app.id]?.let(app::with) ?: app }.sortedByName()

fun List<App>.sortedByName() = sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
