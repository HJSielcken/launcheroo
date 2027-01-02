package nl.sielcken.launcheroo.apps

import kotlin.test.Test
import kotlin.test.assertEquals

class AppSearchTest {
    private class Item(override val label: String, val weight: Double = 0.0) : Searchable {
        override val searchText = normalizeForSearch(label)
    }

    private fun search(query: String, vararg items: Item) =
        searchApps(items.toList(), query, Item::weight).map { it.label }

    @Test
    fun `names that start with the query come first, then later words, then the rest`() {
        assertEquals(
            listOf("Maps", "Google Maps", "Bitmaps"),
            search("map", Item("Bitmaps"), Item("Google Maps"), Item("Maps"), Item("Clock")),
        )
    }

    @Test
    fun `a later word still counts when the query also appears inside an earlier word`() {
        assertEquals(listOf("Recap Cap", "Recap"), search("cap", Item("Recap"), Item("Recap Cap")))
    }

    @Test
    fun `apps that are used more win a tie`() {
        assertEquals(listOf("Calendar", "Calculator"), search("cal", Item("Calculator", 1.0), Item("Calendar", 5.0)))
    }

    @Test
    fun `the app picked before comes first`() {
        val items = listOf(Item("Maps", 5.0), Item("Bitmaps"))
        assertEquals("Bitmaps", searchApps(items, "map", Item::weight) { it.label == "Bitmaps" }.first().label)
    }

    @Test
    fun `case and accents do not matter`() {
        assertEquals(listOf("Café Één"), search("CAFE een", Item("Café Één")))
    }

    @Test
    fun `typos are forgiven when nothing matches`() {
        val apps = arrayOf(Item("YouTube"), Item("YT Music"), Item("Clock"), Item("Google Maps"))
        for (typed in listOf("yotube", "yuotube", "yuotu", "youtbe")) assertEquals(listOf("YouTube"), search(typed, *apps))
        assertEquals(listOf("Google Maps"), search("mpas", *apps))
        assertEquals(emptyList(), search("spotify", *apps))
        assertEquals(emptyList(), search("xyz", *apps))
    }

    @Test
    fun `an empty query finds nothing`() {
        assertEquals(emptyList(), search("  ", Item("Maps")))
    }
}
