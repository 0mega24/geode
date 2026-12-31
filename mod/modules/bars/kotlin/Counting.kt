package dev.omega24.geode.module.bars

import dev.omega24.geode.hud.approach
import kotlin.math.abs
import kotlin.math.roundToInt

/** A number that runs to its new amount instead of jumping there. The idea is from Skyblock Tweaks (mrfast). */
class Counting(private val isSmooth: () -> Boolean) {
    private var at = -1f

    /** What to write now, on the way to [amount]. */
    fun value(amount: Int) = if (isSmooth() && at >= 0) at.roundToInt() else amount

    /** One tick further; whether it is still on the way. */
    fun step(amount: Int): Boolean {
        if (!isSmooth()) at = -1f
        if (!isSmooth() || at == amount.toFloat()) return false
        at = if (at < 0 || abs(at - amount) < 1) amount.toFloat() else approach(at, amount.toFloat(), TICK, RATE)
        return true
    }

    private companion object {
        const val TICK = 0.05f
        const val RATE = 10f
    }
}
