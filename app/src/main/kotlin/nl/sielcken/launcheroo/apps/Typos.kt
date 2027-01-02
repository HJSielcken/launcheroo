package nl.sielcken.launcheroo.apps

fun allowedTypos(typed: String) = if (typed.length < 4) 0 else if (typed.length < 7) 1 else 2

/** Changed, missing, extra or swapped letters between [typed] and the start of [word] that fits it best. */
fun typos(typed: String, word: String): Int {
    var beforeLast = IntArray(0)
    var last = IntArray(word.length + 1) { it }
    for (i in typed.indices) {
        val row = IntArray(word.length + 1)
        row[0] = i + 1
        for (j in word.indices) {
            val changed = last[j] + if (typed[i] == word[j]) 0 else 1
            row[j + 1] = minOf(changed, last[j + 1] + 1, row[j] + 1)
            if (i > 0 && j > 0 && typed[i] == word[j - 1] && typed[i - 1] == word[j]) {
                row[j + 1] = minOf(row[j + 1], beforeLast[j - 1] + 1)
            }
        }
        beforeLast = last
        last = row
    }
    return last.min()
}
