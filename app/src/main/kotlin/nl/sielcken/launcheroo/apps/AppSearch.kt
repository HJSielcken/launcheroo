package nl.sielcken.launcheroo.apps

import java.text.Normalizer

interface Searchable {
    val label: String
    val searchText: String
}

private val accents = Regex("\\p{Mn}+")

/** Lower case without accents, so "cafe" finds "Café". */
fun normalizeForSearch(text: String): String =
    Normalizer.normalize(text.trim(), Normalizer.Form.NFD).replace(accents, "").lowercase()

/**
 * Items matching [query], best first: names that start with it, then names with a later word that
 * starts with it, then names that contain it. [weight] breaks ties, highest first. An item that
 * [isPick] accepts goes before all others.
 */
fun <T : Searchable> searchApps(
    apps: List<T>,
    query: String,
    weight: (T) -> Double,
    isPick: (T) -> Boolean = { false },
): List<T> {
    val text = normalizeForSearch(query)
    if (text.isEmpty()) return emptyList()
    return apps
        .mapNotNull { app -> matchRank(app.searchText, text)?.let { app to it } }
        .sortedWith(compareBy<Pair<T, Int>> { !isPick(it.first) }.thenBy { it.second }.thenByDescending { weight(it.first) })
        .map { it.first }
}

private fun matchRank(name: String, query: String): Int? {
    var index = name.indexOf(query)
    if (index < 0) return null
    if (index == 0) return 0
    while (index > 0) {
        if (!name[index - 1].isLetterOrDigit()) return 1
        index = name.indexOf(query, index + 1)
    }
    return 2
}
