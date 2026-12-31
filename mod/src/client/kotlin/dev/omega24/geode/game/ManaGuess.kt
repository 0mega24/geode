package dev.omega24.geode.game

import dev.omega24.geode.game.ActionBar.NowAndMax

/**
 * Hypixel leaves mana out of the action bar while other text needs the room, such as drill fuel all the time that
 * you hold a drill. Until it is back, this counts on: what you use goes off, and it fills as fast as it did before.
 */
class ManaGuess {
    /** Null until Hypixel said it once. */
    var amount: NowAndMax? = null
        private set
    var isGuess = false
        private set

    private var exact = 0f

    // The part of the maximum that comes back in a second; the start value is that of the game without bonuses.
    private var refill = 0.02f
    private var lastReal = 0L
    private var lastTick = 0L
    private var lastUse = ""
    private var lastUseTime = 0L

    fun read(bar: ActionBar, now: Long) {
        val real = bar.mana
        if (real != null) {
            val before = amount
            if (before != null && !isGuess && real.max == before.max && real.now > before.now && real.now < real.max) {
                learn((real.now - before.now) / real.max.toFloat())
            }
            amount = real
            exact = real.now.toFloat()
            isGuess = false
            lastReal = now
            lastTick = now
        }
        val use = bar.manaUse ?: return
        // The same line comes again while it is on the screen.
        if (real == null &&
            (use.text != lastUse || now - lastUseTime > REPEAT)
        ) {
            exact = (exact - use.mana).coerceAtLeast(0f)
        }
        lastUse = use.text
        lastUseTime = now
    }

    /** It comes back once a second, so one step is what a second gives. More than that is an item that gives mana. */
    private fun learn(step: Float) {
        if (step in 0.01f..0.08f) refill = step
    }

    fun tick(now: Long) {
        val last = amount ?: return
        if (now - lastReal < MISSING) return
        isGuess = true
        // Overflow stays as it is.
        if (exact <
            last.max
        ) {
            exact = (exact + refill * last.max * (now - lastTick) / 1000).coerceAtMost(last.max.toFloat())
        }
        lastTick = now
        amount = NowAndMax(exact.toInt(), last.max)
    }

    private companion object {
        const val MISSING = 1500L
        const val REPEAT = 2500L
    }
}
