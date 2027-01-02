package nl.sielcken.launcheroo.ui

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.AnimationUtils
import kotlin.math.abs
import kotlin.math.exp

/** Moves a value to its target like a spring that does not bounce. It goes on at the speed the finger had. */
class Spring(private val view: View, private val onMove: (Float) -> Unit) {
    private var from = 0f
    private var target = 0f
    private var velocity = 0f
    private var startTime = 0L
    private var onEnd: () -> Unit = {}

    private val step = object : Runnable {
        override fun run() {
            val time = (AnimationUtils.currentAnimationTimeMillis() - startTime) / 1000f
            val distance = from - target
            val left = (distance + (velocity + STIFFNESS * distance) * time) * exp(-STIFFNESS * time)
            // A fast finger would take it past the target.
            if (abs(left) < 0.5f || left * distance < 0) return finish()
            onMove(target + left)
            view.postOnAnimation(this)
        }
    }

    /** [velocity] is in pixels per second. */
    fun start(from: Float, target: Float, velocity: Float, animate: Boolean, onEnd: () -> Unit) {
        stop()
        this.from = from
        this.target = target
        this.velocity = velocity
        this.onEnd = onEnd
        if (!animate || from == target || !ValueAnimator.areAnimatorsEnabled()) return finish()
        startTime = AnimationUtils.currentAnimationTimeMillis()
        view.postOnAnimation(step)
    }

    fun stop() {
        view.removeCallbacks(step)
    }

    private fun finish() {
        onMove(target)
        onEnd()
    }

    private companion object {
        /** Almost there after about 0.3 seconds. */
        const val STIFFNESS = 18f
    }
}
