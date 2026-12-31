package dev.omega24.geode.module.glacite

/** How long you are in this mineshaft and how long you can stay; after MineshaftCaveInTimer of SkyHanni (LGPL-2.1). */
class Stay(private val since: Long) {
    private var cold: Int? = null
    private var firstAt = 0L
    private var gained = 0
    private var isTold = false

    /** When your cold is at 100, as fast as it came until now; null while nobody can tell. */
    private var freezesAt: Long? = null

    fun cold(new: Int, now: Long) {
        val old = cold
        if (new == old || (old == null && new == 0)) return
        cold = new
        if (old == null) {
            firstAt = now
            return
        }
        gained += (new - old).coerceAtLeast(0)
        if (gained > 0 && now > firstAt) freezesAt = now + (MOST - new) * (now - firstAt) / gained
    }

    fun time(now: Long) = now - since

    /** Until nobody can come in any more; 0 after it. */
    fun entrance(now: Long) = (CAVES_IN - time(now)).coerceAtLeast(0)

    /** True once, shortly before the entrance is closed. */
    fun isClosing(now: Long) = (!isTold && entrance(now) in 1..SOON).also { isTold = isTold || it }

    fun freezes(now: Long) = freezesAt?.let { (it - now).coerceAtLeast(0) }

    private companion object {
        const val MOST = 100
        const val CAVES_IN = 60_000L
        const val SOON = 15_000L
    }
}
