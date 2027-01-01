package nl.sielcken.launcheroo.search

import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.data.LaunchHistory

enum class SearchTab { FREQUENT, RECENT, NEW }

/** The apps under a tab. Before there is any history, the alphabet fills the gaps. */
fun appsForTab(tab: SearchTab, apps: List<App>, history: LaunchHistory, now: Long, count: Int): List<App> =
    when (tab) {
        SearchTab.FREQUENT -> apps.sortedByDescending { history.score(it.id, now) }
        SearchTab.RECENT -> apps.sortedByDescending { history.records[it.id]?.lastLaunch ?: 0 }
        SearchTab.NEW -> apps.sortedByDescending { it.updatedAt }
    }.take(count)
