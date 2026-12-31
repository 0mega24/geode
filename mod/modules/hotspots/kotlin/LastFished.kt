package dev.omega24.geode.module.hotspots

import net.minecraft.world.phys.Vec3

/** The hotspot that your bobber was in last, and whether it went away. */
class LastFished {
    private var last: Triple<Int, Vec3, Long>? = null
    private var goneAt = 0L

    fun see(id: Int, at: Vec3, now: Long) {
        last = Triple(id, at, now)
        goneAt = 0
    }

    fun forget() {
        last = null
    }

    /** True once. Its text also goes when you change worlds, a moment before the world does, and when you walk away. */
    fun isGone(there: Set<Int>, me: Vec3, now: Long): Boolean {
        val (id, at, seen) = last ?: return false
        if (id in there) {
            goneAt = 0
            return false
        }
        if (now - seen > LONG || !me.closerThan(at, FAR)) {
            last = null
            return false
        }
        if (goneAt == 0L) goneAt = now
        if (now - goneAt < WAIT) return false
        last = null
        return true
    }

    private companion object {
        const val WAIT = 150L
        const val LONG = 60_000L
        const val FAR = 30.0
    }
}
