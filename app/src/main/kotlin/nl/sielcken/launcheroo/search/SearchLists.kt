package nl.sielcken.launcheroo.search

import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.data.LaunchHistory

enum class SearchTab { FREQUENT, RECENT, NEW }

/** The apps under a tab. Before there is enough history, the [placed] apps fill the gaps, then the alphabet. */
fun appsForTab(
    tab: SearchTab,
    apps: List<App>,
    history: LaunchHistory,
    now: Long,
    count: Int,
    placed: List<String> = emptyList(),
): List<App> {
    val places = placed.withIndex().associate { (index, id) -> id to index }
    val byPlace = compareBy<App> { places[it.id] ?: Int.MAX_VALUE }
    return when (tab) {
        SearchTab.FREQUENT -> apps.sortedWith(compareByDescending<App> { history.score(it.id, now) }.then(byPlace))
        SearchTab.RECENT -> apps.sortedWith(compareByDescending<App> { history.records[it.id]?.lastLaunch ?: 0 }.then(byPlace))
        SearchTab.NEW -> apps.sortedByDescending { it.updatedAt }
    }.take(count)
}
