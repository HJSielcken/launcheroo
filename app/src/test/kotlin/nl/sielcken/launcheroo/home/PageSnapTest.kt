package nl.sielcken.launcheroo.home

import kotlin.test.Test
import kotlin.test.assertEquals

class PageSnapTest {
    private fun settle(scrollX: Int, startPage: Int, velocityX: Float = 0f) =
        pageAfterSwipe(scrollX, 1000, startPage, velocityX, flingVelocity = 400f, pageCount = 3)

    @Test
    fun `a slow swipe turns the page just before halfway, in both directions`() {
        assertEquals(0, settle(scrollX = 400, startPage = 0))
        assertEquals(1, settle(scrollX = 440, startPage = 0))
        assertEquals(1, settle(scrollX = 600, startPage = 1))
        assertEquals(0, settle(scrollX = 560, startPage = 1))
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
