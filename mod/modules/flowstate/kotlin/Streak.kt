package dev.omega24.geode.module.flowstate

/** Blocks in a row with less than ten seconds between them, after FlowstateHelper of SkyHanni (LGPL-2.1). */
class Streak {
    var blocks = 0
        private set
    private var ends = 0L

    /** Milliseconds until it is lost; 0 when there is none. */
    fun left(now: Long) = (ends - now).coerceAtLeast(0)

    fun add(count: Int, now: Long) {
        blocks += count
        ends = now + LASTS
    }

    /** How many it had. */
    fun end(): Int = blocks.also {
        blocks = 0
        ends = 0
    }

    /** What an enchantment of this [level] adds now. */
    fun speed(level: Int) = minOf(blocks, FULL) * level

    companion object {
        const val FULL = 200
        private const val LASTS = 10_000L
    }
}
