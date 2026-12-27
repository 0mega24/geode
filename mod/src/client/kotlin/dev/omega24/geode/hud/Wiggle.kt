package dev.omega24.geode.hud

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** A short shake of an item that you used, so you see that the click arrived. */
class Wiggle {
    private val starts = HashMap<Int, Long>()

    fun start(slot: Int) {
        val now = System.nanoTime()
        // A held button uses the item again and again; each shake may end first.
        if ((now - (starts[slot] ?: 0)) / 1e9 > LENGTH) starts[slot] = now
    }

    /** How far to turn now, in radians. */
    fun angle(slot: Int): Float {
        val time = (System.nanoTime() - (starts[slot] ?: return 0f)) / 1e9
        if (time > LENGTH) {
            starts.remove(slot)
            return 0f
        }
        return (sin(time * TURNS * 2 * PI) * exp(-time * CALM) * FAR).toFloat()
    }

    private companion object {
        const val LENGTH = 0.35
        const val TURNS = 9.0
        const val CALM = 8.0
        const val FAR = 0.32
    }
}
