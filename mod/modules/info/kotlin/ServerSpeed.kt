package dev.omega24.geode.module.info

/** The ticks in a second of the server, by the time between its time packets: as in Odin (BSD-3). */
class ServerSpeed {
    private val samples = ArrayDeque<Double>()
    private var last: Long? = null

    /** The server sends the time every 20 ticks. */
    fun time(now: Long) {
        last?.let { samples.addLast(speed(now - it)) }
        if (samples.size > MOST) samples.removeFirst()
        last = now
    }

    fun reset() {
        samples.clear()
        last = null
    }

    /** Null while there is too little to say it: the first values after a change of world are wrong. */
    fun tps(now: Long): Double? {
        if (samples.size < LEAST) return null
        val silence = now - (last ?: return null)
        return if (silence > STILL) (samples + speed(silence)).average() else samples.average()
    }

    private fun speed(gap: Long) = (20 * SECOND / gap.coerceAtLeast(1)).coerceAtMost(20.0)

    private companion object {
        const val SECOND = 1000.0
        const val LEAST = 3
        const val MOST = 10

        /** Longer without a packet than this, in milliseconds, and the server stands still. */
        const val STILL = 2000L
    }
}
