package dev.omega24.geode.game

/**
 * A shard that you get goes to the Hunting Box or to the inventory, and the chat tells of it in both cases. Leaves out
 * what the other of the two already said, whichever came first.
 */
class ShardsOnce {
    private class Said(val gain: Gain, val time: Long, var left: Int)

    private val said = ArrayList<Said>()

    /** What of [gain] is new; null when nothing is. */
    fun read(gain: Gain, now: Long): Gain? {
        if (gain.count <= 0 || !gain.plainName.endsWith(" Shard")) return gain
        said.removeAll { now - it.time > SOON || it.left == 0 }
        var count = gain.count
        for (other in said) {
            if (other.gain.source == gain.source || other.gain.plainName != gain.plainName) continue
            val same = minOf(count, other.left)
            other.left -= same
            count -= same
        }
        if (count == 0) return null
        return gain.copy(count = count).also { said += Said(it, now, count) }
    }

    private companion object {
        /** The items of a message can come some ticks before or after it. */
        const val SOON = 2_000L
    }
}
