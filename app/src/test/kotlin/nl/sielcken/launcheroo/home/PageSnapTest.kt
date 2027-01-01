package nl.sielcken.launcheroo.home

import kotlin.test.Test
import kotlin.test.assertEquals

class PageSnapTest {
    private fun settle(scrollX: Int, startPage: Int, velocityX: Float = 0f) =
        pageAfterSwipe(scrollX, 1000, startPage, velocityX, flingVelocity = 400f, pageCount = 3)

    @Test
    fun `a slow swipe settles on the nearest page`() {
        assertEquals(0, settle(scrollX = 400, startPage = 0))
        assertEquals(1, settle(scrollX = 600, startPage = 0))
    }

    @Test
    fun `a fast swipe moves one page even when short`() {
        assertEquals(1, settle(scrollX = 50, startPage = 0, velocityX = -900f))
        assertEquals(1, settle(scrollX = 1950, startPage = 2, velocityX = 900f))
    }

    @Test
    fun `swiping stops at the first and last page`() {
        assertEquals(0, settle(scrollX = 0, startPage = 0, velocityX = 900f))
        assertEquals(2, settle(scrollX = 2000, startPage = 2, velocityX = -900f))
    }
}
