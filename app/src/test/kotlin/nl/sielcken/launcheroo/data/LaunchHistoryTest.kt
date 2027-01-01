package nl.sielcken.launcheroo.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LaunchHistoryTest {
    private val day = 24 * 60 * 60 * 1000L

    @Test
    fun `every launch counts and the last one is remembered`() {
        val history = LaunchHistory().afterLaunch("a", 1000).afterLaunch("a", 1000)
        assertEquals(2.0, history.score("a", 1000))
        assertEquals(1000, history.records.getValue("a").lastLaunch)
    }

    @Test
    fun `a launch counts half after a week`() {
        assertEquals(0.5, LaunchHistory().afterLaunch("a", 0).score("a", 7 * day), 0.001)
    }

    @Test
    fun `a new habit overtakes an old one`() {
        var history = LaunchHistory()
        repeat(10) { history = history.afterLaunch("old", 0) }
        repeat(3) { history = history.afterLaunch("new", 28 * day) }
        assertTrue(history.score("new", 28 * day) > history.score("old", 28 * day))
    }
}
