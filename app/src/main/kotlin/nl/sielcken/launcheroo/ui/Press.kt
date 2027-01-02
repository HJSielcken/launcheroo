package nl.sielcken.launcheroo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

// An icon gets a little smaller under the finger. The same everywhere.
const val PRESSED_SCALE = 0.9f
const val PRESS_MS = 80L
const val RELEASE_MS = 200L

@Composable
fun Modifier.shrinksWhenPressed(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (pressed) PRESSED_SCALE else 1f,
        if (pressed) tween(PRESS_MS.toInt()) else spring(dampingRatio = 0.5f, stiffness = 800f),
    )
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
