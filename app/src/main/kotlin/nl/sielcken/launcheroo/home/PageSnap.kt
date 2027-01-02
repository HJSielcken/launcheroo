package nl.sielcken.launcheroo.home

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sign

/** Measured in Nova Launcher, like the other timings and distances of the home screen. */
private const val TURN_FRACTION = 0.42f

/**
 * The page to settle on when a swipe ends. A fast swipe moves one page in its direction; a slow one
 * turns the page after [TURN_FRACTION] of its width. [velocityX] is the finger's velocity: negative moves to the next page.
 */
fun pageAfterSwipe(
    scrollX: Int,
    pageWidth: Int,
    startPage: Int,
    velocityX: Float,
    flingVelocity: Float,
    pageCount: Int,
    firstPage: Int = 0,
): Int {
    if (pageWidth <= 0) return startPage
    val target = when {
        abs(velocityX) < flingVelocity -> {
            val moved = scrollX.toFloat() / pageWidth - startPage
            startPage + (moved + (0.5f - TURN_FRACTION) * sign(moved)).roundToInt()
        }
        velocityX < 0 -> startPage + 1
        else -> startPage - 1
    }
    return target.coerceIn(firstPage, pageCount - 1)
}

/** How far past the ends the pages move for a finger at [pulled]: less and less, and never more than [most]. */
fun stretch(pulled: Float, first: Float, last: Float, most: Float): Float {
    val inside = pulled.coerceIn(first, last)
    val past = pulled - inside
    return inside + sign(past) * most * (1 - exp(-abs(past) * STRETCH / most))
}

/** The opposite of [stretch], to continue from where the pages are. */
fun unstretch(position: Float, first: Float, last: Float, most: Float): Float {
    val inside = position.coerceIn(first, last)
    val past = position - inside
    return inside - sign(past) * most / STRETCH * ln(1 - (abs(past) / most).coerceAtMost(0.99f))
}

private const val STRETCH = 0.4f
