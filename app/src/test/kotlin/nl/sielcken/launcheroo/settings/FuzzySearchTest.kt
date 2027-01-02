package nl.sielcken.launcheroo.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class FuzzySearchTest {
    private val settings = listOf(
        "Columns" to "grid layout", "Rows" to "grid layout", "Icon size" to "bigger scale",
        "Icon pack" to "theme", "Swipe down" to "gesture notifications",
    )

    private fun search(query: String) = fuzzySearch(settings, query, { it.first }, { it.second }).map { it.first }

    @Test
    fun `names and related words are found`() {
        assertEquals(listOf("Icon size", "Icon pack"), search("icon"))
        assertEquals(listOf("Columns", "Rows"), search("grid"))
        assertEquals(listOf("Icon size"), search("size icon"))
    }

    @Test
    fun `typos and missing letters are forgiven`() {
        assertEquals(listOf("Columns"), search("colums"))
        assertEquals(listOf("Columns"), search("clmns"))
        assertEquals(listOf("Swipe down"), search("notificatons"))
        assertEquals(listOf("Swipe down"), search("swpie"))
    }

    @Test
    fun `a name comes before a related word`() {
        val items = listOf("Theme" to "pack", "Pack" to "theme")
        assertEquals(listOf("Pack", "Theme"), fuzzySearch(items, "pack", { it.first }, { it.second }).map { it.first })
    }

    @Test
    fun `other words find nothing and an empty search shows all`() {
        assertEquals(emptyList(), search("bluetooth"))
        assertEquals(settings.size, search(" ").size)
    }
}
