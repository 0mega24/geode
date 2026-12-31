package dev.omega24.geode.hud

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp

/** A value that swings to where it should be, goes a bit too far and settles. Any frame rate looks the same. */
class Spring(var value: Float, private val stiffness: Float = 420f, private val damping: Float = 22f) {
    /** Set it to give a push. */
    var speed = 0f

    fun step(target: Float, seconds: Float): Float {
        val isOff = seconds > AT_ONCE
        if (isOff || (abs(target - value) < STILL && abs(speed) < STILL * 10)) {
            speed = 0f
            value = target
            return value
        }
        // Long frames are cut in pieces, or the spring would fly away.
        val steps = ceil(seconds / LONGEST).toInt().coerceAtLeast(1)
        val time = seconds / steps
        repeat(steps) {
            speed += ((target - value) * stiffness - speed * damping) * time
            value += speed * time
        }
        return value
    }

    private companion object {
        const val STILL = 0.001f
        const val LONGEST = 0.008f

        /** No picture takes so long; with movement off all of the way goes by in one. */
        const val AT_ONCE = 1f
    }
}

/** Goes closer to [target], fast at first; [rate] is about how many such steps fit in a second. */
fun approach(value: Float, target: Float, seconds: Float, rate: Float) =
    if (abs(target - value) < 0.0005f) target else target + (value - target) * exp(-rate * seconds)
