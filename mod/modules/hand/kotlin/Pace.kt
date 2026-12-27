package dev.omega24.geode.module.hand

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The swing of a tool in time with the blocks: it comes down when the block breaks. The phase counts swings and never
 * jumps; only its speed changes, so a wrong guess looks like a slower or faster arm.
 */
class Pace {
    private var before = 0f
    private var now = 0f
    private var speed = 1f / USUAL

    /** A new block, which should take this many ticks; null for one that you have not broken yet. */
    fun block(ticks: Float?) {
        val part = now - floor(now)
        val swings = ((ticks ?: USUAL) / BEAT + part).roundToInt().coerceAtLeast(1)
        speed = ((swings - part) / (ticks ?: USUAL)).coerceAtMost(1f / FASTEST)
    }

    fun tick() {
        before = now
        now += speed
    }

    /** Ends the swing that is under way. Returns whether it is over. */
    fun finish(): Boolean {
        val end = floor(now)
        if (end > before || now == end) {
            before = 0f
            now = 0f
            return true
        }
        tick()
        return false
    }

    /** From 0 to 1, as the game counts a swing. */
    fun at(partial: Float) = (before + (now - before) * partial).let { it - floor(it) }

    companion object {
        /** Ticks of a swing in the game. */
        private const val USUAL = 6f

        /** A block that takes longer gets more than one swing. */
        private const val BEAT = 9f

        /** Blocks that break at once would make the arm tremble. */
        private const val FASTEST = 5f
    }
}
