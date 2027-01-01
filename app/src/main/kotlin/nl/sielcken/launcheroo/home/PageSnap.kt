package nl.sielcken.launcheroo.home

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The page to settle on when a swipe ends. A fast swipe moves one page in its direction; otherwise
 * the nearest page wins. [velocityX] is the finger's velocity: negative moves to the next page.
 */
fun pageAfterSwipe(
    scrollX: Int,
    pageWidth: Int,
    startPage: Int,
    velocityX: Float,
    flingVelocity: Float,
    pageCount: Int,
): Int {
    if (pageWidth <= 0) return startPage
    val target = when {
        abs(velocityX) < flingVelocity -> (scrollX.toFloat() / pageWidth).roundToInt()
        velocityX < 0 -> startPage + 1
        else -> startPage - 1
    }
    return target.coerceIn(0, pageCount - 1)
}
