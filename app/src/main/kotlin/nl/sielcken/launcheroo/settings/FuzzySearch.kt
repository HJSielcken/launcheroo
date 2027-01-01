package nl.sielcken.launcheroo.settings

import nl.sielcken.launcheroo.apps.normalizeForSearch

/** Searches names and related words, forgiving typos and missing letters. Best match first. */
fun <T> fuzzySearch(items: List<T>, query: String, name: (T) -> String, related: (T) -> String): List<T> {
    val wanted = words(query)
    if (wanted.isEmpty()) return items
    return items
        .mapNotNull { item ->
            val rank = rank(wanted, words(name(item))) ?: rank(wanted, words(related(item)))?.plus(RELATED)
            rank?.let { item to it }
        }
        .sortedBy { it.second }
        .map { it.first }
}

private const val RELATED = 100

private fun words(text: String) = normalizeForSearch(text).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

/** Every word of the query must match. Lower is better. */
private fun rank(query: List<String>, words: List<String>): Int? =
    query.sumOf { part -> words.mapNotNull { rank(part, it) }.minOrNull() ?: return null }

private fun rank(part: String, word: String): Int? = when {
    word.startsWith(part) -> 0
    part in word -> 1
    typos(part, word) <= allowedTypos(part) -> 2
    part.length >= 3 && part[0] == word[0] && isSubsequence(part, word) -> 3
    else -> null
}

private fun allowedTypos(part: String) = if (part.length < 4) 0 else if (part.length < 7) 1 else 2

private fun isSubsequence(part: String, word: String): Boolean {
    var found = 0
    for (letter in word) if (found < part.length && part[found] == letter) found++
    return found == part.length
}

/** Changed, missing or extra letters between [part] and the start of [word] that fits it best. */
private fun typos(part: String, word: String): Int {
    var row = IntArray(word.length + 1) { it }
    for (i in part.indices) {
        val next = IntArray(word.length + 1)
        next[0] = i + 1
        for (j in word.indices) {
            next[j + 1] = minOf(row[j] + if (part[i] == word[j]) 0 else 1, row[j + 1] + 1, next[j] + 1)
        }
        row = next
    }
    return row.min()
}
