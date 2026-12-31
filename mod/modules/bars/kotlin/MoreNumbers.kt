package dev.omega24.geode.module.bars

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
import kotlin.math.roundToLong

/**
 * What follows from your health and defense. The sums are from SkyblockTweaks (LGPL-3.0), the change of the health over a
 * second from SkyblockAddons (LGPL-3.0).
 */
class MoreNumbers {
    private var defense: Int? = null
    private var before: Int? = null
    private var ticks = 0

    /** Another island may not say it, and has another health. */
    fun leave() {
        defense = null
        before = null
        ticks = 0
    }

    fun read(bar: ActionBar) {
        defense = bar.defense ?: defense
    }

    /** So much normal damage you can take now. */
    fun effective(health: NowAndMax) = defense?.let { (health.now * (1 + it / 100.0)).roundToLong() }

    /** So much of normal damage never arrives, in percent. */
    val reduction get() = defense?.let { it / (it + 100.0) * 100 }

    /** What the last second did to your [health]; null in between, and when it did nothing. */
    fun tick(health: NowAndMax): Int? {
        val old = before ?: health.now.also { before = it }
        if (++ticks < SECOND) return null
        ticks = 0
        before = health.now
        return (health.now - old).takeIf { it != 0 }
    }

    private companion object {
        const val SECOND = 20
    }
}
