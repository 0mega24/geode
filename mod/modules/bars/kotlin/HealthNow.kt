package dev.omega24.geode.module.bars

import dev.omega24.geode.game.ActionBar.NowAndMax
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Your health between two action bars. In the Rift they have none, and there the hearts of the game are the real
 * health, as in Skysoft's CustomBarState (LGPL-3.0).
 */
class HealthNow {
    /** Null until it is known. */
    var amount: NowAndMax? = null
        private set

    private var isRift = false

    // What Hypixel said last, and the health that the game had then.
    private var said: NowAndMax? = null
    private var saidAt = 0f

    fun read(health: NowAndMax, inGame: Float) {
        if (isRift) return
        said = health
        saidAt = inGame
        amount = health
    }

    fun tick(inGame: Float, most: Float, isRift: Boolean) {
        if (this.isRift != isRift) {
            this.isRift = isRift
            said = null
            amount = null
        }
        if (most <= 0) return
        if (isRift) {
            amount = NowAndMax(ceil(inGame).toInt(), ceil(most).toInt())
            return
        }
        val said = said ?: return
        val change = (inGame - saidAt) / most * said.max
        amount = said.copy(now = (said.now + change).roundToInt().coerceAtLeast(0))
    }
}
