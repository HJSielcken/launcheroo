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

    @Test
    fun `pages move less and less past the ends`() {
        fun at(pulled: Float) = stretch(pulled, 0f, 2000f, most = 100f)
        assertEquals(700f, at(700f))
        assertEquals(true, at(2100f) in 2030f..2040f)
        assertEquals(true, at(-9000f) in -100f..-99f)
        assertEquals(2100f, unstretch(at(2100f), 0f, 2000f, most = 100f), 0.5f)
    }
}
