package nl.sielcken.launcheroo.apps

/** Packs write "Play Store" as "play_store" or "playstore". */
fun imageName(text: String) = normalizeForSearch(text).filter(Char::isLetterOrDigit)

/** All [images] by name, with the ones that look made for an app called [label] first. */
fun imagesFor(label: String, images: List<String>): List<String> {
    val whole = imageName(label)
    val words = label.split(' ', '-').map(::imageName).filter { it.length >= 3 }
    return images.sortedWith(
        compareBy(
            { image ->
                val name = imageName(image)
                when {
                    whole.isNotEmpty() && name == whole -> 0
                    whole.isNotEmpty() && whole in name -> 1
                    words.any { it in name } -> 2
                    else -> 3
                }
            },
            { it },
        ),
    )
}
